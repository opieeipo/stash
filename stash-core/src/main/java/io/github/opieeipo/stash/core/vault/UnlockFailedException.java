// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.vault;

/**
 * Thrown when GCM authentication fails on decrypt. A wrong passphrase and a tampered/corrupted
 * vault are cryptographically indistinguishable, so the message names both.
 */
public final class UnlockFailedException extends VaultException {

    public UnlockFailedException(Throwable cause) {
        super("unlock failed: incorrect passphrase, or the vault file is corrupted/tampered", cause);
    }
}
