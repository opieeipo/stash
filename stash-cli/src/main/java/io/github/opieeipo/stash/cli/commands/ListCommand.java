// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.ExitCodes;
import io.github.opieeipo.stash.cli.VaultCommand;
import io.github.opieeipo.stash.core.model.EnvVar;
import io.github.opieeipo.stash.core.vault.UnlockedVault;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

@Command(name = "list", description = "List the environment variables of an environment.")
public final class ListCommand extends VaultCommand {

    @Parameters(index = "0", paramLabel = "<environment>")
    String envName;

    @Option(names = "--reveal", description = "Show values marked secret")
    boolean reveal;

    @Override
    protected Integer run() throws IOException {
        try (UnlockedVault unlocked = openVault()) {
            List<EnvVar> vars = requireEnvironment(unlocked.vault(), envName).entries(EnvVar.class);
            if (global.json) {
                json(vars.stream()
                        .map(v -> Map.of(
                                "key", v.key(),
                                "value", !v.secret() || reveal ? v.value() : "<secret>",
                                "secret", v.secret()))
                        .toList());
            } else if (vars.isEmpty()) {
                info("No variables in '" + envName + "'");
            } else {
                for (EnvVar v : vars) {
                    out().printf("%-32s %s%n", v.key(), !v.secret() || reveal ? v.value() : "<secret>");
                }
            }
        }
        return ExitCodes.OK;
    }
}
