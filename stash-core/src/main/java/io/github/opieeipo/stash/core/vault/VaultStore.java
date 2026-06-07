// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.vault;

import io.github.opieeipo.stash.core.crypto.AeadCipher;
import io.github.opieeipo.stash.core.crypto.Argon2idKdf;
import io.github.opieeipo.stash.core.crypto.KdfParams;
import io.github.opieeipo.stash.core.crypto.SecretBytes;
import io.github.opieeipo.stash.core.model.Vault;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import javax.crypto.AEADBadTagException;

/**
 * High-level vault lifecycle: create, open, save, change passphrase.
 *
 * <p>Saves are atomic: encrypt to {@code <vault>.tmp} (created with 600 permissions), fsync, copy
 * the current vault to {@code <vault>.bak}, then atomically rename the temp file into place. A
 * crash at any point leaves either the old vault or the new one — never a torn file.
 */
public final class VaultStore {

    public static final String BACKUP_SUFFIX = ".bak";
    private static final String TMP_SUFFIX = ".tmp";

    private static final Set<PosixFilePermission> FILE_PERMS = PosixFilePermissions.fromString("rw-------");
    private static final Set<PosixFilePermission> DIR_PERMS = PosixFilePermissions.fromString("rwx------");

    private final SecureRandom random;

    public VaultStore() {
        this(new SecureRandom());
    }

    public VaultStore(SecureRandom random) {
        this.random = random;
    }

    /** Creates a new empty vault at {@code path}. Fails if the file already exists. */
    public UnlockedVault create(Path path, char[] passphrase) throws IOException {
        return create(path, passphrase, null);
    }

    /**
     * Creates a new empty vault; with a non-null {@code keyfileSecret} the vault requires the
     * keyfile (mixed in as the Argon2 secret input) on every future unlock.
     */
    public UnlockedVault create(Path path, char[] passphrase, byte[] keyfileSecret) throws IOException {
        if (Files.exists(path)) {
            throw new FileAlreadyExistsException(path.toString());
        }
        createPrivateDirectories(path.toAbsolutePath().getParent());
        KdfParams params = KdfParams.generate(random);
        int kdfId = keyfileSecret == null
                ? VaultFileCodec.KDF_ID_ARGON2ID
                : VaultFileCodec.KDF_ID_ARGON2ID_KEYFILE;
        SecretBytes key = Argon2idKdf.deriveKey(passphrase, keyfileSecret, params);
        UnlockedVault unlocked = new UnlockedVault(Vault.empty(Instant.now()), kdfId, params, key);
        save(path, unlocked);
        return unlocked;
    }

    /** Opens and decrypts a passphrase-only vault. */
    public UnlockedVault open(Path path, char[] passphrase) throws IOException {
        return open(path, passphrase, null);
    }

    /** Opens and decrypts the vault, with the keyfile secret when the vault requires one. */
    public UnlockedVault open(Path path, char[] passphrase, byte[] keyfileSecret) throws IOException {
        if (!Files.exists(path)) {
            throw new VaultNotFoundException(path);
        }
        VaultFileCodec.Decoded decoded = VaultFileCodec.decode(Files.readAllBytes(path));
        if (decoded.requiresKeyfile() && keyfileSecret == null) {
            throw new KeyfileRequiredException();
        }
        if (!decoded.requiresKeyfile() && keyfileSecret != null) {
            throw new VaultException("this vault does not use a keyfile; remove --keyfile");
        }
        SecretBytes key = Argon2idKdf.deriveKey(passphrase, keyfileSecret, decoded.kdfParams());
        byte[] plaintext;
        try {
            plaintext = AeadCipher.decrypt(key.bytes(), decoded.nonce(), decoded.aad(), decoded.ciphertext());
        } catch (AEADBadTagException e) {
            key.close();
            throw new UnlockFailedException(e);
        }
        try {
            return new UnlockedVault(VaultJson.fromBytes(plaintext), decoded.kdfId(), decoded.kdfParams(), key);
        } finally {
            Arrays.fill(plaintext, (byte) 0);
        }
    }

    /** Reads only the (authenticated-but-public) header. Does not require the passphrase. */
    public VaultFileCodec.Decoded readHeader(Path path) throws IOException {
        if (!Files.exists(path)) {
            throw new VaultNotFoundException(path);
        }
        return VaultFileCodec.decode(Files.readAllBytes(path));
    }

    /** Encrypts with a fresh nonce and writes atomically. */
    public void save(Path path, UnlockedVault unlocked) throws IOException {
        byte[] nonce = AeadCipher.randomNonce(random);
        byte[] aad = VaultFileCodec.aadFor(unlocked.kdfId(), unlocked.kdfParams(), nonce);
        byte[] plaintext = VaultJson.toBytes(unlocked.vault());
        byte[] ciphertext;
        try {
            ciphertext = AeadCipher.encrypt(unlocked.key().bytes(), nonce, aad, plaintext);
        } finally {
            Arrays.fill(plaintext, (byte) 0);
        }
        writeAtomically(path, VaultFileCodec.encode(unlocked.kdfId(), unlocked.kdfParams(), nonce, ciphertext));
    }

    /**
     * Re-derives with a fresh salt under the new passphrase and re-encrypts. The keyfile mode of
     * the result follows {@code newKeyfileSecret}: null detaches a keyfile, non-null attaches or
     * keeps one.
     */
    public UnlockedVault changePassphrase(
            Path path, UnlockedVault current, char[] newPassphrase, byte[] newKeyfileSecret)
            throws IOException {
        KdfParams newParams = KdfParams.generate(random);
        int newKdfId = newKeyfileSecret == null
                ? VaultFileCodec.KDF_ID_ARGON2ID
                : VaultFileCodec.KDF_ID_ARGON2ID_KEYFILE;
        SecretBytes newKey = Argon2idKdf.deriveKey(newPassphrase, newKeyfileSecret, newParams);
        UnlockedVault next = new UnlockedVault(current.vault(), newKdfId, newParams, newKey);
        save(path, next);
        current.close();
        return next;
    }

    private void writeAtomically(Path path, byte[] fileBytes) throws IOException {
        Path dir = path.toAbsolutePath().getParent();
        createPrivateDirectories(dir);
        Path tmp = path.resolveSibling(path.getFileName() + TMP_SUFFIX);
        Files.deleteIfExists(tmp);
        try {
            try (FileChannel channel = FileChannel.open(tmp, openOptionsForCreate(), fileAttributes())) {
                channel.write(java.nio.ByteBuffer.wrap(fileBytes));
                channel.force(true);
            }
            if (Files.exists(path)) {
                Files.copy(path, path.resolveSibling(path.getFileName() + BACKUP_SUFFIX),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            }
            Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static Set<StandardOpenOption> openOptionsForCreate() {
        return Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    }

    private static FileAttribute<?>[] fileAttributes() {
        if (posix()) {
            return new FileAttribute<?>[] {PosixFilePermissions.asFileAttribute(FILE_PERMS)};
        }
        // Windows: no POSIX permissions; the user-profile ACL is the (documented) fallback.
        return new FileAttribute<?>[0];
    }

    private static void createPrivateDirectories(Path dir) throws IOException {
        if (dir == null || Files.isDirectory(dir)) {
            return;
        }
        if (posix()) {
            Files.createDirectories(dir, PosixFilePermissions.asFileAttribute(DIR_PERMS));
        } else {
            Files.createDirectories(dir);
        }
    }

    private static boolean posix() {
        return java.nio.file.FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
    }
}
