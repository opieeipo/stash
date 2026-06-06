// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.model;

/** A free-form secure note. */
public record Note(String key, String text) implements Entry {

    public Note {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("note key must not be blank");
        }
        text = text == null ? "" : text;
    }
}
