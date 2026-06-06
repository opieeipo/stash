// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.vault;

/** Base class for vault errors. */
public class VaultException extends RuntimeException {

    public VaultException(String message) {
        super(message);
    }

    public VaultException(String message, Throwable cause) {
        super(message, cause);
    }
}
