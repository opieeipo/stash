// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Root of the decrypted vault payload. Immutable; mutating operations return a new instance.
 *
 * <p>The {@code schemaVersion} versions the JSON payload independently of the binary file framing
 * (see {@code VaultFileCodec}). Bump it when the payload structure changes incompatibly.
 */
public record Vault(int schemaVersion, Instant createdAt, Instant updatedAt, List<Environment> environments) {

    public static final int CURRENT_SCHEMA_VERSION = 1;

    public Vault {
        environments = environments == null ? List.of() : List.copyOf(environments);
    }

    public static Vault empty(Instant now) {
        return new Vault(CURRENT_SCHEMA_VERSION, now, now, List.of());
    }

    public Optional<Environment> environment(String name) {
        return environments.stream().filter(e -> e.name().equals(name)).findFirst();
    }

    /** Adds the environment, or replaces the existing one with the same name. */
    public Vault withEnvironment(Environment env, Instant now) {
        List<Environment> next = new ArrayList<>(environments);
        next.removeIf(e -> e.name().equals(env.name()));
        next.add(env);
        return new Vault(schemaVersion, createdAt, now, next);
    }

    public Vault withoutEnvironment(String name, Instant now) {
        List<Environment> next = new ArrayList<>(environments);
        next.removeIf(e -> e.name().equals(name));
        return new Vault(schemaVersion, createdAt, now, next);
    }
}
