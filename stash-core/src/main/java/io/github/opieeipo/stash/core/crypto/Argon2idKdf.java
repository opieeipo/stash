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
        Argon2Parameters argon2 = new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withMemoryAsKB(params.memoryKib())
                .withIterations(params.iterations())
                .withParallelism(params.parallelism())
                .withSalt(params.salt())
                .build();
        Argon2BytesGenerator generator = new Argon2BytesGenerator();
        generator.init(argon2);
        byte[] key = new byte[KdfParams.KEY_LENGTH];
        generator.generateBytes(passphrase, key);
        return new SecretBytes(key);
    }
}
