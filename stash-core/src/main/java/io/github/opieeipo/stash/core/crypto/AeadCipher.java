// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.crypto;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * AES-256-GCM via the JDK's built-in provider. A fresh random 96-bit nonce MUST be used for every
 * encryption under the same key; callers obtain one from {@link #randomNonce(SecureRandom)}.
 *
 * <p>With random nonces the NIST SP 800-38D collision bound allows ~2^32 encryptions per key —
 * far beyond any realistic number of vault saves.
 */
public final class AeadCipher {

    public static final int NONCE_LENGTH = 12;
    public static final int TAG_LENGTH_BITS = 128;

    private AeadCipher() {}

    public static byte[] randomNonce(SecureRandom random) {
        byte[] nonce = new byte[NONCE_LENGTH];
        random.nextBytes(nonce);
        return nonce;
    }

    /** Returns ciphertext with the 16-byte GCM tag appended (JCE convention). */
    public static byte[] encrypt(byte[] key, byte[] nonce, byte[] aad, byte[] plaintext) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_LENGTH_BITS, nonce));
            cipher.updateAAD(aad);
            return cipher.doFinal(plaintext);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM encryption failed", e);
        }
    }

    /**
     * @throws AEADBadTagException if the key is wrong or the ciphertext/AAD was tampered with —
     *     GCM cannot distinguish the two.
     */
    public static byte[] decrypt(byte[] key, byte[] nonce, byte[] aad, byte[] ciphertext)
            throws AEADBadTagException {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_LENGTH_BITS, nonce));
            cipher.updateAAD(aad);
            return cipher.doFinal(ciphertext);
        } catch (AEADBadTagException e) {
            throw e;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM decryption failed", e);
        }
    }
}
