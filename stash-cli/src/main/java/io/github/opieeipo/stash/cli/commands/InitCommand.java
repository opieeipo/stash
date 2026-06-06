// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.ExitCodes;
import io.github.opieeipo.stash.cli.VaultCommand;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import picocli.CommandLine.Command;

@Command(name = "init", description = "Create a new encrypted vault.")
public final class InitCommand extends VaultCommand {

    @Override
    protected Integer run() throws IOException {
        Path path = global.vaultPath();
        if (Files.exists(path)) {
            err().println("error: vault already exists at " + path);
            return ExitCodes.ERROR;
        }
        char[] passphrase = readNewPassphrase("New master passphrase");
        try {
            store().create(path, passphrase).close();
        } finally {
            Arrays.fill(passphrase, (char) 0);
        }
        if (global.json) {
            json(Map.of("vault", path.toString(), "created", true));
        } else {
            info("Created vault at " + path);
        }
        return ExitCodes.OK;
    }
}
