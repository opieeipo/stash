// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.ExitCodes;
import io.github.opieeipo.stash.cli.VaultCommand;
import io.github.opieeipo.stash.core.vault.VaultNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** Copies the vault file as-is — the backup stays fully encrypted. No passphrase needed. */
@Command(name = "backup", description = "Copy the encrypted vault file to a backup location.")
public final class BackupCommand extends VaultCommand {

    @Option(names = {"-o", "--out"}, paramLabel = "<path>", description = "Destination (default: <vault>.backup-<date>)")
    Path out;

    @Override
    protected Integer run() throws IOException {
        Path vault = global.vaultPath();
        if (!Files.exists(vault)) {
            throw new VaultNotFoundException(vault);
        }
        Path dest = out != null
                ? out
                : vault.resolveSibling(vault.getFileName() + ".backup-" + LocalDate.now());
        Files.copy(vault, dest, StandardCopyOption.REPLACE_EXISTING);
        if (global.json) {
            json(Map.of("backup", dest.toString(), "created", true));
        } else {
            info("Backed up vault to " + dest + " (still encrypted)");
        }
        return ExitCodes.OK;
    }
}
