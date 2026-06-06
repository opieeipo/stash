// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.model;

/**
 * An environment variable. {@code secret} controls display redaction only — every entry is
 * encrypted at rest regardless.
 */
public record EnvVar(String key, String value, boolean secret) implements Entry {

    public EnvVar {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("env var key must not be blank");
        }
        value = value == null ? "" : value;
    }
}
