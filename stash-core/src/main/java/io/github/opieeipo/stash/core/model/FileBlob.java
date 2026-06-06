// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.model;

import java.util.Arrays;
import java.util.Objects;

/**
 * An arbitrary file stored in the vault (kubeconfig, .npmrc, certificate, ...). Content is held
 * raw and serialized as base64 inside the encrypted JSON payload. Intended for KB-scale config
 * files; {@link #SOFT_LIMIT_BYTES} is a sanity threshold callers should warn above.
 */
public record FileBlob(String key, String filename, String contentType, byte[] content) implements Entry {

    public static final int SOFT_LIMIT_BYTES = 1024 * 1024;

    public FileBlob {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("file key must not be blank");
        }
        filename = filename == null ? key : filename;
        contentType = contentType == null ? "application/octet-stream" : contentType;
        content = content == null ? new byte[0] : content;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof FileBlob other
                && key.equals(other.key)
                && filename.equals(other.filename)
                && contentType.equals(other.contentType)
                && Arrays.equals(content, other.content);
    }

    @Override
    public int hashCode() {
        return Objects.hash(key, filename, contentType, Arrays.hashCode(content));
    }

    @Override
    public String toString() {
        return "FileBlob[key=%s, filename=%s, contentType=%s, %d bytes]"
                .formatted(key, filename, contentType, content.length);
    }
}
