// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli;

import io.github.opieeipo.stash.core.model.Environment;
import io.github.opieeipo.stash.core.model.Vault;
import io.github.opieeipo.stash.core.vault.UnlockFailedException;
import io.github.opieeipo.stash.core.vault.UnlockedVault;
import io.github.opieeipo.stash.core.vault.VaultException;
import io.github.opieeipo.stash.core.vault.VaultNotFoundException;
import io.github.opieeipo.stash.core.vault.VaultStore;
import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.function.UnaryOperator;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Spec;

/**
 * Base class for all commands: passphrase resolution, vault open/save plumbing, output writers,
 * and the exception → exit-code mapping.
 */
public abstract class VaultCommand implements Callable<Integer> {

    @Mixin
    protected GlobalOptions global;

    @Spec
    protected CommandSpec spec;

    private final VaultStore store = new VaultStore();
    private BufferedReader stdin;

    @Override
    public final Integer call() {
        try {
            return run();
        } catch (CliException e) {
            err().println("error: " + e.getMessage());
            return e.exitCode();
        } catch (VaultNotFoundException e) {
            err().println("error: " + e.getMessage());
            return ExitCodes.VAULT_NOT_FOUND;
        } catch (io.github.opieeipo.stash.core.vault.KeyfileRequiredException e) {
            err().println("error: " + e.getMessage());
            return ExitCodes.UNLOCK_FAILED;
        } catch (UnlockFailedException e) {
            err().println("error: " + e.getMessage());
            return ExitCodes.UNLOCK_FAILED;
        } catch (VaultException | IllegalArgumentException | IOException e) {
            err().println("error: " + e.getMessage());
            return ExitCodes.ERROR;
        }
    }

    protected abstract Integer run() throws IOException;

    // ---- output -------------------------------------------------------------------------

    protected PrintWriter out() {
        return spec.commandLine().getOut();
    }

    protected PrintWriter err() {
        return spec.commandLine().getErr();
    }

    protected void json(Object value) {
        out().println(Json.write(value));
    }

    protected void info(String message) {
        if (!global.quiet && !global.json) {
            out().println(message);
        }
    }

    // ---- stdin / passphrase --------------------------------------------------------------

    /** Shared reader so the passphrase line and any value lines come off the same buffer. */
    protected BufferedReader stdin() {
        if (stdin == null) {
            stdin = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        }
        return stdin;
    }

    protected String stdinLine() throws IOException {
        String line = stdin().readLine();
        if (line == null) {
            throw new CliException("unexpected end of stdin");
        }
        return line;
    }

    /**
     * Resolution order: --passphrase-stdin → $STASH_PASSPHRASE (discouraged; see threat model) →
     * interactive no-echo prompt. Never accepted as a command-line argument.
     */
    protected char[] readPassphrase() throws IOException {
        if (global.passphraseStdin) {
            return stdinLine().toCharArray();
        }
        String env = System.getenv("STASH_PASSPHRASE");
        if (env != null && !env.isEmpty()) {
            return env.toCharArray();
        }
        Console console = System.console();
        if (console == null) {
            throw new CliException(
                    "no interactive console available; pass the passphrase with --passphrase-stdin"
                            + (global.json ? " (required in --json mode)" : ""));
        }
        char[] passphrase = console.readPassword("Master passphrase: ");
        if (passphrase == null || passphrase.length == 0) {
            throw new CliException("empty passphrase");
        }
        return passphrase;
    }

    /** As {@link #readPassphrase()} but with an interactive confirmation prompt. */
    protected char[] readNewPassphrase(String label) throws IOException {
        if (global.passphraseStdin || System.getenv("STASH_PASSPHRASE") != null) {
            return readPassphrase();
        }
        Console console = System.console();
        if (console == null) {
            throw new CliException("no interactive console available; pass the passphrase with --passphrase-stdin");
        }
        char[] first = console.readPassword(label + ": ");
        if (first == null || first.length == 0) {
            throw new CliException("empty passphrase");
        }
        char[] second = console.readPassword(label + " (again): ");
        boolean match = second != null && Arrays.equals(first, second);
        if (second != null) {
            Arrays.fill(second, (char) 0);
        }
        if (!match) {
            Arrays.fill(first, (char) 0);
            throw new CliException("passphrases do not match");
        }
        return first;
    }

    // ---- vault plumbing -------------------------------------------------------------------

    protected VaultStore store() {
        return store;
    }

    /** Reads the keyfile secret if a keyfile is configured; null otherwise. */
    protected byte[] keyfileSecret() throws IOException {
        java.nio.file.Path keyfile = global.keyfilePath();
        if (keyfile == null) {
            return null;
        }
        if (!java.nio.file.Files.isRegularFile(keyfile)) {
            throw new CliException("keyfile not found: " + keyfile, ExitCodes.NOT_FOUND);
        }
        try (var secret = io.github.opieeipo.stash.core.crypto.Keyfiles.secretFrom(keyfile)) {
            return secret.bytes().clone();
        }
    }

    /** Opens the vault read-only for this command. Caller must close (try-with-resources). */
    protected UnlockedVault openVault() throws IOException {
        char[] passphrase = readPassphrase();
        byte[] keyfileSecret = keyfileSecret();
        try {
            return store.open(global.vaultPath(), passphrase, keyfileSecret);
        } finally {
            Arrays.fill(passphrase, (char) 0);
            if (keyfileSecret != null) {
                Arrays.fill(keyfileSecret, (byte) 0);
            }
        }
    }

    /** Load–transform–save under a single unlock. */
    protected void updateVault(UnaryOperator<Vault> update) throws IOException {
        try (UnlockedVault unlocked = openVault()) {
            store.save(global.vaultPath(), unlocked.withVault(update.apply(unlocked.vault())));
        }
    }

    /**
     * Copies a secret to the clipboard and (by default) clears it again after a delay — but only
     * if the clipboard still holds our value. Unavailable in --json mode by design: the GUI does
     * its own clipboard handling.
     */
    protected void copyToClipboard(String value, int clearAfterSeconds, String label) throws IOException {
        if (global.json) {
            throw new CliException("--copy is not available in --json mode");
        }
        Clipboard.copy(value);
        if (clearAfterSeconds > 0) {
            info("Copied " + label + " to clipboard; clearing in " + clearAfterSeconds + "s (Ctrl-C keeps it)");
            try {
                Thread.sleep(clearAfterSeconds * 1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            Clipboard.clearIfUnchanged(value);
            info("Clipboard cleared");
        } else {
            info("Copied " + label + " to clipboard (will not auto-clear)");
        }
    }

    public static Environment requireEnvironment(Vault vault, String name) {
        return vault.environment(name)
                .orElseThrow(() -> new CliException("no environment named '" + name + "'", ExitCodes.NOT_FOUND));
    }

    protected static Instant now() {
        return Instant.now();
    }
}
