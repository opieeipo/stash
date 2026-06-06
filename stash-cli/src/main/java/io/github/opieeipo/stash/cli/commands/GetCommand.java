// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.CliException;
import io.github.opieeipo.stash.cli.ExitCodes;
import io.github.opieeipo.stash.cli.VaultCommand;
import io.github.opieeipo.stash.core.model.EnvVar;
import io.github.opieeipo.stash.core.vault.UnlockedVault;
import java.io.IOException;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

@Command(name = "get", description = "Print the value of an environment variable.")
public final class GetCommand extends VaultCommand {

    @Parameters(index = "0", paramLabel = "<environment>")
    String envName;

    @Parameters(index = "1", paramLabel = "<key>")
    String key;

    @Option(names = "--reveal", description = "Required to print values marked secret")
    boolean reveal;

    @Override
    protected Integer run() throws IOException {
        try (UnlockedVault unlocked = openVault()) {
            EnvVar var = requireEnvironment(unlocked.vault(), envName)
                    .entry(EnvVar.class, key)
                    .orElseThrow(() -> new CliException(
                            "no variable '" + key + "' in environment '" + envName + "'", ExitCodes.NOT_FOUND));

            if (var.secret() && !reveal) {
                throw new CliException("'" + key + "' is marked secret; pass --reveal to print it");
            }
            if (global.json) {
                json(Map.of("environment", envName, "key", key, "value", var.value(), "secret", var.secret()));
            } else {
                out().println(var.value());
            }
        }
        return ExitCodes.OK;
    }
}
