// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.model;

import java.util.Map;

/**
 * A username/password credential with optional extra fields (e.g. "url", "totp-secret").
 *
 * <p>The password is held as a {@code String}: the value necessarily materializes as an immutable
 * string inside the JSON (de)serializer anyway, so a char[] here would only pretend to add control.
 * The master passphrase — which gates everything — is handled as zeroable char[]/byte[] instead.
 * See docs/THREAT_MODEL.md.
 */
public record Credential(String key, String username, String password, Map<String, String> fields)
        implements Entry {

    public Credential {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("credential key must not be blank");
        }
        username = username == null ? "" : username;
        password = password == null ? "" : password;
        fields = fields == null ? Map.of() : Map.copyOf(fields);
    }
}
