// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.vault;

/** Thrown when a vault was created with a keyfile and none was supplied at unlock. */
public final class KeyfileRequiredException extends VaultException {

    public KeyfileRequiredException() {
        super("this vault requires a keyfile (pass --keyfile <path>)");
    }
}
