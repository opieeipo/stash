// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.crypto;

import java.util.Arrays;

/**
 * A char[] secret (typically the master passphrase) zeroed on {@link #close()}. Same best-effort
 * caveats as {@link SecretBytes}.
 */
public final class SecretChars implements AutoCloseable {

    private final char[] value;
    private boolean closed;

    public SecretChars(char[] value) {
        this.value = value;
    }

    /** Direct reference — do not copy unless required, and never retain past close(). */
    public char[] chars() {
        if (closed) {
            throw new IllegalStateException("secret already destroyed");
        }
        return value;
    }

    @Override
    public void close() {
        if (!closed) {
            Arrays.fill(value, (char) 0);
            closed = true;
        }
    }
}
