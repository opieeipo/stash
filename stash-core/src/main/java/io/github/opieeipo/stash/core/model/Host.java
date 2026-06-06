// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.model;

/** A reachable host within an environment. */
public record Host(String host, int port, String username) {

    public Host {
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("host must not be blank");
        }
        username = username == null ? "" : username;
    }
}
