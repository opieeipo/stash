// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A named development environment: the unit Stash organizes everything around. Bundles env vars,
 * credentials, notes, files, SSH keys, and connection metadata.
 */
public record Environment(String name, String description, ConnectionMeta connection, List<Entry> entries) {

    public Environment {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("environment name must not be blank");
        }
        description = description == null ? "" : description;
        connection = connection == null ? ConnectionMeta.none() : connection;
        entries = entries == null ? List.of() : List.copyOf(entries);
    }

    public static Environment create(String name, String description) {
        return new Environment(name, description, ConnectionMeta.none(), List.of());
    }

    /** Entries are unique per (concrete type, key). */
    public <T extends Entry> Optional<T> entry(Class<T> type, String key) {
        return entries(type).stream().filter(e -> e.key().equals(key)).findFirst();
    }

    public <T extends Entry> List<T> entries(Class<T> type) {
        return entries.stream().filter(type::isInstance).map(type::cast).toList();
    }

    /** Adds the entry, or replaces the existing entry of the same concrete type and key. */
    public Environment withEntry(Entry entry) {
        List<Entry> next = new ArrayList<>(entries);
        next.removeIf(e -> e.getClass().equals(entry.getClass()) && e.key().equals(entry.key()));
        next.add(entry);
        return new Environment(name, description, connection, next);
    }

    public Environment withoutEntry(Class<? extends Entry> type, String key) {
        List<Entry> next = new ArrayList<>(entries);
        next.removeIf(e -> type.isInstance(e) && e.key().equals(key));
        return new Environment(name, description, connection, next);
    }

    public Environment renamed(String newName) {
        return new Environment(newName, description, connection, entries);
    }
}
