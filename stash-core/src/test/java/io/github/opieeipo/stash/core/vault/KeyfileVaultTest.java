// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.vault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.opieeipo.stash.core.crypto.Keyfiles;
import io.github.opieeipo.stash.core.crypto.SecretBytes;
import io.github.opieeipo.stash.core.model.EnvVar;
import io.github.opieeipo.stash.core.model.Environment;
import io.github.opieeipo.stash.core.model.Vault;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class KeyfileVaultTest {

    private static final char[] PASSPHRASE = "test passphrase".toCharArray();

    @TempDir
    Path dir;

    private Path vault;
    private Path keyfile;
    private byte[] secret;

    @BeforeEach
    void setUp() throws Exception {
        vault = dir.resolve("kf.stash");
        keyfile = dir.resolve("stash.key");
        Keyfiles.generate(keyfile, new SecureRandom());
        try (SecretBytes s = Keyfiles.secretFrom(keyfile)) {
            secret = s.bytes().clone();
        }
    }

    private static Vault sample() {
        Instant now = Instant.parse("2026-06-07T12:00:00Z");
        return Vault.empty(now).withEnvironment(
                Environment.create("e", "").withEntry(new EnvVar("K", "v", true)), now);
    }

    @Test
    void keyfileVaultRoundTrips() throws Exception {
        VaultStore store = new VaultStore();
        try (UnlockedVault created = store.create(vault, PASSPHRASE.clone(), secret)) {
            store.save(vault, created.withVault(sample()));
        }
        try (UnlockedVault reopened = store.open(vault, PASSPHRASE.clone(), secret)) {
            assertThat(reopened.vault()).isEqualTo(sample());
            assertThat(reopened.kdfId()).isEqualTo(VaultFileCodec.KDF_ID_ARGON2ID_KEYFILE);
        }
    }

    @Test
    void correctPassphraseAloneIsInsufficient() throws Exception {
        VaultStore store = new VaultStore();
        store.create(vault, PASSPHRASE.clone(), secret).close();

        // no keyfile → refused before any crypto
        assertThatThrownBy(() -> store.open(vault, PASSPHRASE.clone()))
                .isInstanceOf(KeyfileRequiredException.class);

        // wrong keyfile → decryption failure, even with the right passphrase
        Path wrong = dir.resolve("wrong.key");
        Keyfiles.generate(wrong, new SecureRandom());
        try (SecretBytes wrongSecret = Keyfiles.secretFrom(wrong)) {
            assertThatThrownBy(() -> store.open(vault, PASSPHRASE.clone(), wrongSecret.bytes()))
                    .isInstanceOf(UnlockFailedException.class);
        }
    }

    @Test
    void keyfileOnPassphraseOnlyVaultIsRejected() throws Exception {
        VaultStore store = new VaultStore();
        store.create(vault, PASSPHRASE.clone()).close();
        assertThatThrownBy(() -> store.open(vault, PASSPHRASE.clone(), secret))
                .isInstanceOf(VaultException.class)
                .hasMessageContaining("does not use a keyfile");
    }

    @Test
    void anyFileWorksAsKeyfile() throws Exception {
        Path photo = dir.resolve("vacation.jpg");
        Files.write(photo, "pretend this is a jpeg".getBytes());
        byte[] photoSecret;
        try (SecretBytes s = Keyfiles.secretFrom(photo)) {
            photoSecret = s.bytes().clone();
        }
        VaultStore store = new VaultStore();
        store.create(vault, PASSPHRASE.clone(), photoSecret).close();
        try (UnlockedVault reopened = store.open(vault, PASSPHRASE.clone(), photoSecret)) {
            assertThat(reopened.vault().environments()).isEmpty();
        }
    }

    @Test
    void changePassphraseCanAttachAndDetachKeyfile() throws Exception {
        VaultStore store = new VaultStore();
        // passphrase-only → attach keyfile
        UnlockedVault current = store.create(vault, PASSPHRASE.clone());
        store.changePassphrase(vault, current, PASSPHRASE.clone(), secret).close();
        assertThatThrownBy(() -> store.open(vault, PASSPHRASE.clone()))
                .isInstanceOf(KeyfileRequiredException.class);

        // keyfile → detach again
        UnlockedVault withKeyfile = store.open(vault, PASSPHRASE.clone(), secret);
        store.changePassphrase(vault, withKeyfile, PASSPHRASE.clone(), null).close();
        try (UnlockedVault plain = store.open(vault, PASSPHRASE.clone())) {
            assertThat(plain.kdfId()).isEqualTo(VaultFileCodec.KDF_ID_ARGON2ID);
        }
    }

    @Test
    void kdfIdDowngradeIsTamperEvident() throws Exception {
        VaultStore store = new VaultStore();
        store.create(vault, PASSPHRASE.clone(), secret).close();
        byte[] bytes = Files.readAllBytes(vault);
        bytes[8] = VaultFileCodec.KDF_ID_ARGON2ID; // flip keyfile flag off (offset 8 = KDF_ID)
        Files.write(vault, bytes);
        // header is AAD: the doctored file must not decrypt even with the right passphrase
        assertThatThrownBy(() -> store.open(vault, PASSPHRASE.clone()))
                .isInstanceOf(UnlockFailedException.class);
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void generatedKeyfileHasOwnerOnlyPermissions() throws Exception {
        assertThat(java.nio.file.attribute.PosixFilePermissions.toString(
                        Files.getPosixFilePermissions(keyfile)))
                .isEqualTo("rw-------");
        assertThat(Files.size(keyfile)).isEqualTo(Keyfiles.GENERATED_LENGTH);
    }

    @Test
    void generateRefusesToOverwrite() {
        assertThatThrownBy(() -> Keyfiles.generate(keyfile, new SecureRandom()))
                .isInstanceOf(java.nio.file.FileAlreadyExistsException.class);
    }
}
