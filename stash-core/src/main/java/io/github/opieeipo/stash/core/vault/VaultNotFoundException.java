// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.vault;

import java.nio.file.Path;

/** Thrown when the vault file does not exist. */
public final class VaultNotFoundException extends VaultException {

    public VaultNotFoundException(Path path) {
        super("no vault found at " + path + " (run 'stash init' to create one)");
    }
}
