// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.CliException;
import io.github.opieeipo.stash.cli.VaultCommand;
import io.github.opieeipo.stash.core.model.EnvVar;
import io.github.opieeipo.stash.core.vault.UnlockedVault;
import java.io.IOException;
import java.util.List;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/**
 * Runs a command with an environment's variables injected into the child process — secrets reach
 * the child's environment only, never the disk or this shell:
 * {@code stash run -e staging -- npm start}.
 */
@Command(name = "run", description = "Run a command with the environment's variables injected.")
public final class RunCommand extends VaultCommand {

    @Option(names = {"-e", "--env"}, required = true, paramLabel = "<environment>")
    String envName;

    @Option(names = "--clean", description = "Start from an empty environment instead of inheriting this one")
    boolean clean;

    @Parameters(index = "0..*", paramLabel = "<command>", description = "Command and arguments (after --)")
    List<String> command;

    @Override
    protected Integer run() throws IOException {
        if (command == null || command.isEmpty()) {
            throw new CliException("no command given; usage: stash run -e <env> -- <command> [args...]");
        }
        List<EnvVar> vars;
        try (UnlockedVault unlocked = openVault()) {
            vars = requireEnvironment(unlocked.vault(), envName).entries(EnvVar.class);
        }
        // Vault is closed (key zeroed) before the child runs.
        ProcessBuilder pb = new ProcessBuilder(command).inheritIO();
        if (clean) {
            pb.environment().clear();
        }
        vars.forEach(v -> pb.environment().put(v.key(), v.value()));
        try {
            return pb.start().waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CliException("interrupted while waiting for child process");
        }
    }
}
