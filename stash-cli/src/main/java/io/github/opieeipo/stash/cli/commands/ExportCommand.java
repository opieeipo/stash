// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.ExitCodes;
import io.github.opieeipo.stash.cli.VaultCommand;
import io.github.opieeipo.stash.core.model.EnvVar;
import io.github.opieeipo.stash.core.vault.UnlockedVault;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/**
 * Prints an environment's variables in a shell-evaluable form:
 * {@code eval "$(stash export staging --passphrase-stdin)"}. By design this hands secrets to the
 * calling shell — that is the point — so the command itself never writes anything to disk.
 */
@Command(name = "export", description = "Print env vars for shell eval: eval \"$(stash export <env>)\".")
public final class ExportCommand extends VaultCommand {

    enum Format {
        sh,
        fish,
        dotenv,
        json
    }

    @Parameters(index = "0", paramLabel = "<environment>")
    String envName;

    @Option(names = "--format", paramLabel = "<fmt>", description = "sh | fish | dotenv | json (default: sh)")
    Format format = Format.sh;

    @Override
    protected Integer run() throws IOException {
        try (UnlockedVault unlocked = openVault()) {
            List<EnvVar> vars = requireEnvironment(unlocked.vault(), envName).entries(EnvVar.class);
            switch (format) {
                case sh -> vars.forEach(v -> out().println("export " + v.key() + "=" + shQuote(v.value())));
                case fish -> vars.forEach(v -> out().println("set -gx " + v.key() + " " + shQuote(v.value())));
                case dotenv -> vars.forEach(v -> out().println(v.key() + "=" + v.value()));
                case json -> {
                    Map<String, String> map = new LinkedHashMap<>();
                    vars.forEach(v -> map.put(v.key(), v.value()));
                    json(map);
                }
            }
        }
        return ExitCodes.OK;
    }

    /** POSIX single-quote escaping: wrap in ', turning embedded ' into '\''. */
    static String shQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }
}
