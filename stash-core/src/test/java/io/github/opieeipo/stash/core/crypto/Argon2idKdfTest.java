// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.crypto;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

class Argon2idKdfTest {

    /**
     * Known-answer tests from the reference implementation's test suite
     * (P-H-C/phc-winner-argon2, src/test.c), Argon2id v=19, password "password",
     * salt "somesalt", 32-byte tag.
     */
    @Test
    void matchesReferenceImplementationVector_m256() {
        KdfParams params = new KdfParams(256, 2, 1, "somesalt".getBytes(StandardCharsets.US_ASCII));
        try (SecretBytes key = Argon2idKdf.deriveKey("password".toCharArray(), params)) {
            assertThat(HexFormat.of().formatHex(key.bytes()))
                    .isEqualTo("9dfeb910e80bad0311fee20f9c0e2b12c17987b4cac90c2ef54d5b3021c68bfe");
        }
    }

    @Test
    void matchesReferenceImplementationVector_m262144() {
        KdfParams params = new KdfParams(262144, 2, 1, "somesalt".getBytes(StandardCharsets.US_ASCII));
        try (SecretBytes key = Argon2idKdf.deriveKey("password".toCharArray(), params)) {
            assertThat(HexFormat.of().formatHex(key.bytes()))
                    .isEqualTo("78fe1ec91fb3aa5657d72e710854e4c3d9b9198c742f9616c2f085bed95b2e8c");
        }
    }

    @Test
    void sameInputsDeriveSameKey_differentSaltsDiffer() {
        KdfParams a = new KdfParams(8192, 1, 1, new byte[16]);
        byte[] otherSalt = new byte[16];
        otherSalt[0] = 1;
        KdfParams b = new KdfParams(8192, 1, 1, otherSalt);

        try (SecretBytes k1 = Argon2idKdf.deriveKey("pw".toCharArray(), a);
                SecretBytes k2 = Argon2idKdf.deriveKey("pw".toCharArray(), a);
                SecretBytes k3 = Argon2idKdf.deriveKey("pw".toCharArray(), b)) {
            assertThat(k1.bytes()).isEqualTo(k2.bytes());
            assertThat(k1.bytes()).isNotEqualTo(k3.bytes());
        }
    }

    @Test
    void secretBytesZeroesOnClose() {
        SecretBytes secret = new SecretBytes(new byte[] {1, 2, 3});
        byte[] ref = secret.bytes();
        secret.close();
        assertThat(ref).containsOnly((byte) 0);
    }
}
