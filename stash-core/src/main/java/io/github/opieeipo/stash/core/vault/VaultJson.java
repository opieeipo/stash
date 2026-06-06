// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.vault;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.github.opieeipo.stash.core.model.Vault;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * (De)serializes the decrypted vault payload. Unknown fields are tolerated on read so a newer
 * payload degrades gracefully under an older binary where the schema permits.
 */
public final class VaultJson {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private VaultJson() {}

    public static byte[] toBytes(Vault vault) {
        try {
            return MAPPER.writeValueAsBytes(vault);
        } catch (IOException e) {
            throw new VaultException("failed to serialize vault payload", e);
        }
    }

    public static Vault fromBytes(byte[] json) {
        try {
            Vault vault = MAPPER.readValue(json, Vault.class);
            if (vault.schemaVersion() > Vault.CURRENT_SCHEMA_VERSION) {
                throw new VaultFormatException(
                        "vault payload schema %d is newer than this build supports (%d)"
                                .formatted(vault.schemaVersion(), Vault.CURRENT_SCHEMA_VERSION));
            }
            return vault;
        } catch (IOException e) {
            throw new VaultException("failed to parse vault payload", e);
        }
    }

    static byte[] utf8(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }
}
