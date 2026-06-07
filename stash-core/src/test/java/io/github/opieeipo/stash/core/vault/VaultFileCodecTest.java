// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.vault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.opieeipo.stash.core.crypto.KdfParams;
import org.junit.jupiter.api.Test;

class VaultFileCodecTest {

    private static final KdfParams KDF = new KdfParams(65536, 3, 1, seq(16));
    private static final byte[] NONCE = seq(12);

    private static byte[] seq(int n) {
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) {
            b[i] = (byte) i;
        }
        return b;
    }

    @Test
    void encodeDecodeRoundTrip() {
        byte[] ciphertext = {9, 8, 7, 6, 5};
        byte[] file = VaultFileCodec.encode(VaultFileCodec.KDF_ID_ARGON2ID, KDF, NONCE, ciphertext);

        VaultFileCodec.Decoded decoded = VaultFileCodec.decode(file);
        assertThat(decoded.kdfParams()).isEqualTo(KDF);
        assertThat(decoded.nonce()).isEqualTo(NONCE);
        assertThat(decoded.ciphertext()).isEqualTo(ciphertext);
        assertThat(decoded.aad()).hasSize(50).isEqualTo(VaultFileCodec.aadFor(VaultFileCodec.KDF_ID_ARGON2ID, KDF, NONCE));
    }

    @Test
    void rejectsBadMagic() {
        byte[] file = VaultFileCodec.encode(VaultFileCodec.KDF_ID_ARGON2ID, KDF, NONCE, new byte[] {1});
        file[0] = 'X';
        assertThatThrownBy(() -> VaultFileCodec.decode(file))
                .isInstanceOf(VaultFormatException.class)
                .hasMessageContaining("magic");
    }

    @Test
    void rejectsUnknownFormatVersion() {
        byte[] file = VaultFileCodec.encode(VaultFileCodec.KDF_ID_ARGON2ID, KDF, NONCE, new byte[] {1});
        file[7] = 99;
        assertThatThrownBy(() -> VaultFileCodec.decode(file))
                .isInstanceOf(VaultFormatException.class)
                .hasMessageContaining("version");
    }

    @Test
    void rejectsTruncatedFile() {
        byte[] file = VaultFileCodec.encode(VaultFileCodec.KDF_ID_ARGON2ID, KDF, NONCE, new byte[] {1, 2, 3});
        byte[] truncated = java.util.Arrays.copyOfRange(file, 0, file.length - 2);
        assertThatThrownBy(() -> VaultFileCodec.decode(truncated))
                .isInstanceOf(VaultFormatException.class)
                .hasMessageContaining("length mismatch");
    }
}
