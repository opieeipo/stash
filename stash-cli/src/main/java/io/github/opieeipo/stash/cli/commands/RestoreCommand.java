// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.CliException;
import io.github.opieeipo.stash.cli.ExitCodes;
import io.github.opieeipo.stash.cli.VaultCommand;
import io.github.opieeipo.stash.core.vault.VaultFileCodec;
import io.github.opieeipo.stash.core.vault.VaultFormatException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

@Command(name = "restore", description = "Replace the vault with a backup file (after validating it).")
public final class RestoreCommand extends VaultCommand {

    @Option(names = "--from", required = true, paramLabel = "<path>", description = "Backup file to restore")
    Path from;

    @Override
    protected Integer run() throws IOException {
        if (!Files.exists(from)) {
            throw new CliException("backup file not found: " + from, ExitCodes.NOT_FOUND);
        }
        try {
            VaultFileCodec.decode(Files.readAllBytes(from));
        } catch (VaultFormatException e) {
            throw new CliException("refusing to restore: " + from + " is not a valid Stash vault (" + e.getMessage() + ")");
        }
        Path vault = global.vaultPath();
        if (Files.exists(vault)) {
            Files.copy(vault, vault.resolveSibling(vault.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
        }
        Path parent = vault.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.copy(from, vault, StandardCopyOption.REPLACE_EXISTING);
        if (global.json) {
            json(Map.of("restored", true, "from", from.toString(), "vault", vault.toString()));
        } else {
            info("Restored vault from " + from + " (previous vault saved as .bak)");
        }
        return ExitCodes.OK;
    }
}
