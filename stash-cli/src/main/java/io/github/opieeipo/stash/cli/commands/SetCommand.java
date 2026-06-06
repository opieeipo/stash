// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.ExitCodes;
import io.github.opieeipo.stash.cli.VaultCommand;
import io.github.opieeipo.stash.core.model.EnvVar;
import java.io.IOException;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

@Command(
        name = "set",
        description = "Set an environment variable. Use KEY=VALUE, or bare KEY to read the value from stdin.")
public final class SetCommand extends VaultCommand {

    @Parameters(index = "0", paramLabel = "<environment>")
    String envName;

    @Parameters(index = "1", paramLabel = "KEY=VALUE", description = "Or bare KEY with the value on stdin")
    String assignment;

    @Option(names = {"-s", "--secret"}, description = "Redact this value in listings")
    boolean secret;

    @Override
    protected Integer run() throws IOException {
        String key;
        String value;
        int eq = assignment.indexOf('=');
        if (eq >= 0) {
            key = assignment.substring(0, eq);
            value = assignment.substring(eq + 1);
        } else {
            key = assignment;
            // Read after the passphrase line when --passphrase-stdin is also in play —
            // openVault() below consumes the passphrase first, so read the value lazily there.
            value = null;
        }
        if (key.isBlank()) {
            err().println("error: empty variable name");
            return ExitCodes.USAGE;
        }

        final String finalKey = key;
        final String[] valueHolder = {value};
        updateVault(vault -> {
            var env = requireEnvironment(vault, envName);
            if (valueHolder[0] == null) {
                try {
                    valueHolder[0] = stdinLine();
                } catch (IOException e) {
                    throw new io.github.opieeipo.stash.cli.CliException("could not read value from stdin");
                }
            }
            return vault.withEnvironment(env.withEntry(new EnvVar(finalKey, valueHolder[0], secret)), now());
        });

        if (global.json) {
            json(Map.of("environment", envName, "key", key, "secret", secret, "set", true));
        } else {
            info("Set " + key + " in '" + envName + "'" + (secret ? " (secret)" : ""));
        }
        return ExitCodes.OK;
    }
}
