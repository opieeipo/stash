// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.ExitCodes;
import io.github.opieeipo.stash.cli.VaultCommand;
import io.github.opieeipo.stash.core.vault.VaultFileCodec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import picocli.CommandLine.Command;

@Command(
        name = "status",
        description = "Show vault location and header info. Does not require the passphrase.")
public final class StatusCommand extends VaultCommand {

    @Override
    protected Integer run() throws IOException {
        Path path = global.vaultPath();
        boolean exists = Files.exists(path);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("vault", path.toString());
        result.put("exists", exists);
        if (exists) {
            VaultFileCodec.Decoded decoded = store().readHeader(path);
            result.put("sizeBytes", Files.size(path));
            result.put("kdf", Map.of(
                    "algorithm", "argon2id",
                    "keyfile", decoded.requiresKeyfile(),
                    "memoryKib", decoded.kdfParams().memoryKib(),
                    "iterations", decoded.kdfParams().iterations(),
                    "parallelism", decoded.kdfParams().parallelism()));
        }

        if (global.json) {
            json(result);
        } else if (exists) {
            out().println("Vault:      " + path);
            out().println("Size:       " + result.get("sizeBytes") + " bytes");
            out().println("KDF:        " + store().readHeader(path).kdfParams());
        } else {
            out().println("No vault at " + path + " (run 'stash init' to create one)");
        }
        return ExitCodes.OK;
    }
}
