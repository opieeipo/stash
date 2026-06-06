// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.vault;

/** Thrown when a file is not a Stash vault or uses an unsupported format version. */
public final class VaultFormatException extends VaultException {

    public VaultFormatException(String message) {
        super(message);
    }

    public VaultFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
