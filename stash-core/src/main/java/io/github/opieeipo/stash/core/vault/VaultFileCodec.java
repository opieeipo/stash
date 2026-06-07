// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.vault;

import io.github.opieeipo.stash.core.crypto.AeadCipher;
import io.github.opieeipo.stash.core.crypto.KdfParams;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Binary framing of the vault file. See docs/VAULT_FORMAT.md for the authoritative layout.
 *
 * <pre>
 * offset size field
 *      0    6 MAGIC "STASH\0"
 *      6    2 FORMAT_VERSION (u16) = 1
 *      8    1 KDF_ID (u8)          = 1 (Argon2id)
 *      9    1 AEAD_ID (u8)         = 1 (AES-256-GCM)
 *     10    1 ARGON2_VERSION (u8)  = 0x13
 *     11    4 ARGON2_MEMORY_KIB (u32)
 *     15    4 ARGON2_ITERATIONS (u32)
 *     19    1 ARGON2_PARALLELISM (u8)
 *     20    1 SALT_LEN (u8)        = 16
 *     21   16 SALT
 *     37    1 NONCE_LEN (u8)       = 12
 *     38   12 NONCE
 *     50    4 CIPHERTEXT_LEN (u32)
 *     54    N CIPHERTEXT (16-byte GCM tag appended)
 * </pre>
 *
 * All integers big-endian. Bytes 0..49 (everything before CIPHERTEXT_LEN) are the GCM associated
 * data, so the format version and KDF parameters are tamper-evident: downgrading them breaks the
 * auth tag.
 */
public final class VaultFileCodec {

    static final byte[] MAGIC = {'S', 'T', 'A', 'S', 'H', 0};
    static final int FORMAT_VERSION = 1;
    public static final int KDF_ID_ARGON2ID = 1;
    /** Argon2id with a keyfile supplied as the Argon2 secret input. */
    public static final int KDF_ID_ARGON2ID_KEYFILE = 2;
    static final int AEAD_ID_AES256_GCM = 1;
    static final int ARGON2_VERSION_13 = 0x13;
    static final int HEADER_LENGTH = 50; // everything before CIPHERTEXT_LEN; also the AAD

    private VaultFileCodec() {}

    /** Decoded view of a vault file: header fields plus the raw AAD slice. */
    public record Decoded(int kdfId, KdfParams kdfParams, byte[] nonce, byte[] ciphertext, byte[] aad) {

        public boolean requiresKeyfile() {
            return kdfId == KDF_ID_ARGON2ID_KEYFILE;
        }
    }

    public static byte[] encode(int kdfId, KdfParams kdf, byte[] nonce, byte[] ciphertext) {
        if (nonce.length != AeadCipher.NONCE_LENGTH) {
            throw new IllegalArgumentException("nonce must be " + AeadCipher.NONCE_LENGTH + " bytes");
        }
        if (kdf.salt().length != KdfParams.SALT_LENGTH) {
            throw new IllegalArgumentException("salt must be " + KdfParams.SALT_LENGTH + " bytes");
        }
        if (kdfId != KDF_ID_ARGON2ID && kdfId != KDF_ID_ARGON2ID_KEYFILE) {
            throw new IllegalArgumentException("unknown kdf id " + kdfId);
        }
        ByteBuffer buf = ByteBuffer.allocate(HEADER_LENGTH + 4 + ciphertext.length);
        buf.put(MAGIC);
        buf.putShort((short) FORMAT_VERSION);
        buf.put((byte) kdfId);
        buf.put((byte) AEAD_ID_AES256_GCM);
        buf.put((byte) ARGON2_VERSION_13);
        buf.putInt(kdf.memoryKib());
        buf.putInt(kdf.iterations());
        buf.put((byte) kdf.parallelism());
        buf.put((byte) kdf.salt().length);
        buf.put(kdf.salt());
        buf.put((byte) nonce.length);
        buf.put(nonce);
        buf.putInt(ciphertext.length);
        buf.put(ciphertext);
        return buf.array();
    }

    /** The header slice used as GCM AAD when encrypting a file that will carry these params. */
    public static byte[] aadFor(int kdfId, KdfParams kdf, byte[] nonce) {
        byte[] full = encode(kdfId, kdf, nonce, new byte[0]);
        return Arrays.copyOfRange(full, 0, HEADER_LENGTH);
    }

    public static Decoded decode(byte[] fileBytes) {
        if (fileBytes.length < HEADER_LENGTH + 4) {
            throw new VaultFormatException("file too short to be a Stash vault");
        }
        ByteBuffer buf = ByteBuffer.wrap(fileBytes);
        byte[] magic = new byte[MAGIC.length];
        buf.get(magic);
        if (!Arrays.equals(magic, MAGIC)) {
            throw new VaultFormatException("not a Stash vault (bad magic bytes)");
        }
        int version = Short.toUnsignedInt(buf.getShort());
        if (version != FORMAT_VERSION) {
            throw new VaultFormatException(
                    "unsupported vault format version %d (this build supports %d)".formatted(version, FORMAT_VERSION));
        }
        int kdfId = Byte.toUnsignedInt(buf.get());
        int aeadId = Byte.toUnsignedInt(buf.get());
        int argonVersion = Byte.toUnsignedInt(buf.get());
        boolean knownKdf = kdfId == KDF_ID_ARGON2ID || kdfId == KDF_ID_ARGON2ID_KEYFILE;
        if (!knownKdf || aeadId != AEAD_ID_AES256_GCM || argonVersion != ARGON2_VERSION_13) {
            throw new VaultFormatException(
                    "unsupported algorithm ids (kdf=%d, aead=%d, argon2=0x%02x)".formatted(kdfId, aeadId, argonVersion));
        }
        int memoryKib = buf.getInt();
        int iterations = buf.getInt();
        int parallelism = Byte.toUnsignedInt(buf.get());
        int saltLen = Byte.toUnsignedInt(buf.get());
        if (saltLen != KdfParams.SALT_LENGTH) {
            throw new VaultFormatException("unexpected salt length " + saltLen);
        }
        byte[] salt = new byte[saltLen];
        buf.get(salt);
        int nonceLen = Byte.toUnsignedInt(buf.get());
        if (nonceLen != AeadCipher.NONCE_LENGTH) {
            throw new VaultFormatException("unexpected nonce length " + nonceLen);
        }
        byte[] nonce = new byte[nonceLen];
        buf.get(nonce);
        long ciphertextLen = Integer.toUnsignedLong(buf.getInt());
        if (ciphertextLen != buf.remaining()) {
            throw new VaultFormatException(
                    "ciphertext length mismatch (header says %d, file has %d)".formatted(ciphertextLen, buf.remaining()));
        }
        byte[] ciphertext = new byte[(int) ciphertextLen];
        buf.get(ciphertext);
        byte[] aad = Arrays.copyOfRange(fileBytes, 0, HEADER_LENGTH);
        return new Decoded(kdfId, new KdfParams(memoryKib, iterations, parallelism, salt), nonce, ciphertext, aad);
    }
}
