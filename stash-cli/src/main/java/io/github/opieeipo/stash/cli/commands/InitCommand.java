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
        Path keyfile = global.keyfilePath();
        boolean generatedKeyfile = false;
        if (keyfile != null && !Files.exists(keyfile)) {
            io.github.opieeipo.stash.core.crypto.Keyfiles.generate(keyfile, new java.security.SecureRandom());
            generatedKeyfile = true;
        }
        char[] passphrase = readNewPassphrase("New master passphrase");
        byte[] secret = keyfileSecret();
        try {
            store().create(path, passphrase, secret).close();
        } finally {
            Arrays.fill(passphrase, (char) 0);
            if (secret != null) {
                Arrays.fill(secret, (byte) 0);
            }
        }
        if (global.json) {
            json(Map.of(
                    "vault", path.toString(),
                    "created", true,
                    "keyfile", keyfile == null ? "" : keyfile.toString(),
                    "keyfileGenerated", generatedKeyfile));
        } else {
            info("Created vault at " + path);
            if (keyfile != null) {
                info((generatedKeyfile ? "Generated keyfile at " : "Using keyfile ") + keyfile);
                err().println("WARNING: this vault now requires the keyfile on every unlock.");
                err().println("         Keep a backup copy somewhere separate — if every copy is");
                err().println("         lost, the vault is PERMANENTLY undecryptable. By design.");
            }
        }
        return ExitCodes.OK;
    }
}
