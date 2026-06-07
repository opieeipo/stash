// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.crypto;

import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

/**
 * Argon2id key derivation via Bouncy Castle's lightweight API (no JCE provider registration,
 * no native code). Always Argon2id, version 1.3, 32-byte output.
 */
public final class Argon2idKdf {

    private Argon2idKdf() {}

    /** Derives the AES-256 vault key from the master passphrase. Does not consume the passphrase. */
    public static SecretBytes deriveKey(char[] passphrase, KdfParams params) {
        return deriveKey(passphrase, null, params);
    }

    /**
     * Derives the vault key from the passphrase plus an optional keyfile secret, supplied as the
     * Argon2 native secret (pepper) input per RFC 9106 — not concatenated into the password.
     */
    public static SecretBytes deriveKey(char[] passphrase, byte[] keyfileSecret, KdfParams params) {
        Argon2Parameters.Builder builder = new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withMemoryAsKB(params.memoryKib())
                .withIterations(params.iterations())
                .withParallelism(params.parallelism())
                .withSalt(params.salt());
        if (keyfileSecret != null) {
            builder.withSecret(keyfileSecret);
        }
        Argon2BytesGenerator generator = new Argon2BytesGenerator();
        generator.init(builder.build());
        byte[] key = new byte[KdfParams.KEY_LENGTH];
        generator.generateBytes(passphrase, key);
        return new SecretBytes(key);
    }
}
