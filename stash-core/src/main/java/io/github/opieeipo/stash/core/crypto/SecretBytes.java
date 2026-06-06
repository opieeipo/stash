// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.crypto;

import java.util.Arrays;

/**
 * A byte[] secret that is zeroed on {@link #close()}. Use with try-with-resources.
 *
 * <p>Honesty note: zeroing on the JVM is best-effort. The GC may have copied the array during
 * compaction, and memory may be swapped to disk. This narrows the exposure window and defeats
 * naive heap dumps; it is not a hard guarantee. See docs/THREAT_MODEL.md.
 */
public final class SecretBytes implements AutoCloseable {

    private final byte[] value;
    private boolean closed;

    public SecretBytes(byte[] value) {
        this.value = value;
    }

    /** Direct reference — do not copy unless required, and never retain past close(). */
    public byte[] bytes() {
        if (closed) {
            throw new IllegalStateException("secret already destroyed");
        }
        return value;
    }

    @Override
    public void close() {
        if (!closed) {
            Arrays.fill(value, (byte) 0);
            closed = true;
        }
    }
}
