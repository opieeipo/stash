// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * JSON output for {@code --json} mode. This is the public contract the GUI facade parses — it is
 * deliberately decoupled from the internal vault payload schema.
 */
final class Json {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private Json() {}

    static String write(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("failed to render JSON output", e);
        }
    }
}
