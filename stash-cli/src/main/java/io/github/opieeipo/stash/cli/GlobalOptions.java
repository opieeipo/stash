// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli;

import java.nio.file.Path;
import picocli.CommandLine.Option;

/** Options shared by every command (mixed in per-command). */
public final class GlobalOptions {

    @Option(
            names = "--vault",
            paramLabel = "<path>",
            description = "Vault file (default: $STASH_VAULT or ~/.stash/vault.stash)")
    public Path vaultOverride;

    @Option(
            names = "--keyfile",
            paramLabel = "<path>",
            description = "Keyfile (second factor) for vaults created with one; or $STASH_KEYFILE")
    public Path keyfileOverride;

    @Option(names = "--json", description = "Machine-readable JSON output; never prompts")
    public boolean json;

    @Option(
            names = "--passphrase-stdin",
            description = "Read the master passphrase from the first line of stdin")
    public boolean passphraseStdin;

    @Option(names = {"-q", "--quiet"}, description = "Suppress non-essential output")
    public boolean quiet;

    /** The keyfile to use, or null: --keyfile flag, then $STASH_KEYFILE. */
    public Path keyfilePath() {
        if (keyfileOverride != null) {
            return keyfileOverride;
        }
        String env = System.getenv("STASH_KEYFILE");
        if (env != null && !env.isBlank()) {
            return Path.of(env);
        }
        return null;
    }

    public Path vaultPath() {
        if (vaultOverride != null) {
            return vaultOverride;
        }
        String env = System.getenv("STASH_VAULT");
        if (env != null && !env.isBlank()) {
            return Path.of(env);
        }
        return Path.of(System.getProperty("user.home"), ".stash", "vault.stash");
    }
}
