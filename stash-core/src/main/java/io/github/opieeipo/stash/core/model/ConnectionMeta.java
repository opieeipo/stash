// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.model;

import java.util.List;
import java.util.Map;

/** "How to get in and out" of an environment: hosts, URLs, and free-form extras. */
public record ConnectionMeta(List<Host> hosts, List<String> urls, Map<String, String> extra) {

    public ConnectionMeta {
        hosts = hosts == null ? List.of() : List.copyOf(hosts);
        urls = urls == null ? List.of() : List.copyOf(urls);
        extra = extra == null ? Map.of() : Map.copyOf(extra);
    }

    public static ConnectionMeta none() {
        return new ConnectionMeta(List.of(), List.of(), Map.of());
    }
}
