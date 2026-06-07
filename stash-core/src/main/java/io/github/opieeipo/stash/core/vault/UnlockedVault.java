// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.vault;

import io.github.opieeipo.stash.core.crypto.KdfParams;
import io.github.opieeipo.stash.core.crypto.SecretBytes;
import io.github.opieeipo.stash.core.model.Vault;

/**
 * A decrypted vault plus the derived key that opened it. Holding the key lets a load-modify-save
 * cycle pay the Argon2 cost once. Close when done; the CLI process is short-lived, so the key's
 * lifetime is bounded by the command either way.
 */
public final class UnlockedVault implements AutoCloseable {

    private final Vault vault;
    private final int kdfId;
    private final KdfParams kdfParams;
    private final SecretBytes key;

    UnlockedVault(Vault vault, int kdfId, KdfParams kdfParams, SecretBytes key) {
        this.vault = vault;
        this.kdfId = kdfId;
        this.kdfParams = kdfParams;
        this.key = key;
    }

    public Vault vault() {
        return vault;
    }

    /** {@link VaultFileCodec#KDF_ID_ARGON2ID} or {@link VaultFileCodec#KDF_ID_ARGON2ID_KEYFILE}. */
    public int kdfId() {
        return kdfId;
    }

    public KdfParams kdfParams() {
        return kdfParams;
    }

    SecretBytes key() {
        return key;
    }

    /** Same key and KDF params, updated payload. */
    public UnlockedVault withVault(Vault updated) {
        return new UnlockedVault(updated, kdfId, kdfParams, key);
    }

    @Override
    public void close() {
        key.close();
    }
}
