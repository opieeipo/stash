// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.crypto;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Objects;

/**
 * Argon2id parameters as stored (unencrypted but GCM-authenticated) in the vault file header.
 *
 * <p>Defaults exceed the OWASP Password Storage Cheat Sheet minimums — a local vault unlocks once
 * per command, not per login request, so we can afford memory-hardness a server cannot.
 */
public record KdfParams(int memoryKib, int iterations, int parallelism, byte[] salt) {

    public static final int DEFAULT_MEMORY_KIB = 64 * 1024;
    public static final int DEFAULT_ITERATIONS = 3;
    public static final int DEFAULT_PARALLELISM = 1;
    public static final int SALT_LENGTH = 16;
    public static final int KEY_LENGTH = 32;

    public KdfParams {
        if (memoryKib < 8 || iterations < 1 || parallelism < 1) {
            throw new IllegalArgumentException("invalid Argon2 parameters");
        }
        Objects.requireNonNull(salt, "salt");
        if (salt.length < 8) {
            throw new IllegalArgumentException("salt too short: " + salt.length);
        }
    }

    public static KdfParams generate(SecureRandom random) {
        byte[] salt = new byte[SALT_LENGTH];
        random.nextBytes(salt);
        return new KdfParams(DEFAULT_MEMORY_KIB, DEFAULT_ITERATIONS, DEFAULT_PARALLELISM, salt);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof KdfParams other
                && memoryKib == other.memoryKib
                && iterations == other.iterations
                && parallelism == other.parallelism
                && Arrays.equals(salt, other.salt);
    }

    @Override
    public int hashCode() {
        return Objects.hash(memoryKib, iterations, parallelism, Arrays.hashCode(salt));
    }

    @Override
    public String toString() {
        return "KdfParams[m=%d KiB, t=%d, p=%d]".formatted(memoryKib, iterations, parallelism);
    }
}
