// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.ExitCodes;
import io.github.opieeipo.stash.cli.VaultCommand;
import io.github.opieeipo.stash.core.vault.UnlockedVault;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import picocli.CommandLine.Command;

/**
 * With {@code --passphrase-stdin}, the current passphrase is line 1 and the new passphrase is
 * line 2 (this is the contract the GUI facade uses).
 */
@Command(
        name = "change-passphrase",
        description = "Change the master passphrase (re-encrypts with a fresh salt and key).")
public final class ChangePassphraseCommand extends VaultCommand {

    @Override
    protected Integer run() throws IOException {
        try (UnlockedVault unlocked = openVault()) {
            char[] next = global.passphraseStdin
                    ? stdinLine().toCharArray()
                    : readNewPassphrase("New master passphrase");
            byte[] secret = keyfileSecret(); // keyfile mode is preserved across the change
            try {
                store().changePassphrase(global.vaultPath(), unlocked, next, secret).close();
            } finally {
                Arrays.fill(next, (char) 0);
                if (secret != null) {
                    Arrays.fill(secret, (byte) 0);
                }
            }
        }
        if (global.json) {
            json(Map.of("changed", true));
        } else {
            info("Passphrase changed; vault re-encrypted with a fresh key");
        }
        return ExitCodes.OK;
    }
}
