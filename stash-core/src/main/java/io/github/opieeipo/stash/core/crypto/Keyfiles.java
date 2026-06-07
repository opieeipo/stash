// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.crypto;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Set;

/**
 * Keyfile support: a "something you have" second factor mixed into key derivation as the
 * Argon2 secret (pepper) input.
 *
 * <p>Any file can serve as a keyfile — its SHA-256 digest is the secret, so generated 32-byte
 * keyfiles and arbitrary user-chosen files (a photo, a document) are handled uniformly.
 * Losing every copy of the keyfile makes the vault permanently undecryptable — by design.
 */
public final class Keyfiles {

    public static final int GENERATED_LENGTH = 32;

    private Keyfiles() {}

    /** Generates a new random keyfile with owner-only permissions. Refuses to overwrite. */
    public static void generate(Path path, SecureRandom random) throws IOException {
        byte[] material = new byte[GENERATED_LENGTH];
        random.nextBytes(material);
        try (FileChannel channel = FileChannel.open(path,
                Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE), attributes())) {
            channel.write(java.nio.ByteBuffer.wrap(material));
            channel.force(true);
        } finally {
            java.util.Arrays.fill(material, (byte) 0);
        }
    }

    /** Derives the KDF secret from a keyfile: SHA-256 over its content. */
    public static SecretBytes secretFrom(Path path) throws IOException {
        byte[] content = Files.readAllBytes(path);
        try {
            return new SecretBytes(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        } finally {
            java.util.Arrays.fill(content, (byte) 0);
        }
    }

    private static FileAttribute<?>[] attributes() {
        if (java.nio.file.FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            return new FileAttribute<?>[] {
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))
            };
        }
        return new FileAttribute<?>[0];
    }
}
