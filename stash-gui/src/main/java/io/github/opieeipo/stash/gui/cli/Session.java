// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.gui.cli;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * An unlocked GUI session: vault path + master passphrase held in memory until {@link #lock()}.
 * Every vault operation spawns a fresh CLI subprocess; commands run sequentially on a single
 * worker so Argon2 unlocks don't pile up.
 */
public final class Session {

    private final StashCliClient client;
    private final Path vault;
    private final Path keyfile;
    private char[] passphrase;

    public Session(StashCliClient client, Path vault, char[] passphrase) {
        this(client, vault, passphrase, null);
    }

    public Session(StashCliClient client, Path vault, char[] passphrase, Path keyfile) {
        this.client = client;
        this.vault = vault;
        this.passphrase = passphrase;
        this.keyfile = keyfile;
    }

    public Path vault() {
        return vault;
    }

    public synchronized boolean locked() {
        return passphrase == null;
    }

    /** Zeroes and drops the passphrase. Subsequent authenticated calls fail. */
    public synchronized void lock() {
        if (passphrase != null) {
            Arrays.fill(passphrase, (char) 0);
            passphrase = null;
        }
    }

    public synchronized void replacePassphrase(char[] next) {
        lock();
        passphrase = next;
    }

    /** Runs an authenticated command; extra stdin lines follow the passphrase line. */
    public JsonNode call(List<String> args, String... extraStdin) {
        List<String> stdin = new ArrayList<>();
        synchronized (this) {
            if (passphrase == null) {
                throw new IllegalStateException("session is locked");
            }
            stdin.add(new String(passphrase));
        }
        stdin.addAll(List.of(extraStdin));
        List<String> fullArgs = args;
        if (keyfile != null) {
            fullArgs = new ArrayList<>(args);
            fullArgs.add("--keyfile=" + keyfile);
        }
        return client.runJson(vault, true, fullArgs, stdin);
    }

    /** Runs a command that does not need the passphrase (status, gen, backup, ...). */
    public JsonNode callUnauthenticated(List<String> args) {
        return client.runJson(vault, false, args, List.of());
    }

    public StashCliClient client() {
        return client;
    }
}
