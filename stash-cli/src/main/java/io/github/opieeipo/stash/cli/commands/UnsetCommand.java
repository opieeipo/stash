// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.CliException;
import io.github.opieeipo.stash.cli.ExitCodes;
import io.github.opieeipo.stash.cli.VaultCommand;
import io.github.opieeipo.stash.core.model.EnvVar;
import java.io.IOException;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

@Command(name = "unset", description = "Remove an environment variable.")
public final class UnsetCommand extends VaultCommand {

    @Parameters(index = "0", paramLabel = "<environment>")
    String envName;

    @Parameters(index = "1", paramLabel = "<key>")
    String key;

    @Override
    protected Integer run() throws IOException {
        updateVault(vault -> {
            var env = requireEnvironment(vault, envName);
            if (env.entry(EnvVar.class, key).isEmpty()) {
                throw new CliException(
                        "no variable '" + key + "' in environment '" + envName + "'", ExitCodes.NOT_FOUND);
            }
            return vault.withEnvironment(env.withoutEntry(EnvVar.class, key), now());
        });
        if (global.json) {
            json(Map.of("environment", envName, "key", key, "unset", true));
        } else {
            info("Removed " + key + " from '" + envName + "'");
        }
        return ExitCodes.OK;
    }
}
