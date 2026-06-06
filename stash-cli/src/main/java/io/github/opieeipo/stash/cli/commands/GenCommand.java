// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.ExitCodes;
import io.github.opieeipo.stash.cli.VaultCommand;
import io.github.opieeipo.stash.core.gen.PasswordGenerator;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

@Command(name = "gen", description = "Generate passwords or diceware passphrases. Does not touch the vault.")
public final class GenCommand extends VaultCommand {

    @Option(names = {"-l", "--length"}, paramLabel = "<n>", description = "Password length (default 20)")
    int length = 20;

    @Option(names = "--no-upper", description = "Exclude uppercase letters")
    boolean noUpper;

    @Option(names = "--no-lower", description = "Exclude lowercase letters")
    boolean noLower;

    @Option(names = "--no-digits", description = "Exclude digits")
    boolean noDigits;

    @Option(names = "--no-symbols", description = "Exclude symbols")
    boolean noSymbols;

    @Option(names = {"-n", "--count"}, paramLabel = "<n>", description = "How many to generate (default 1)")
    int count = 1;

    @Option(names = "--passphrase", description = "Generate an EFF-wordlist passphrase instead")
    boolean passphrase;

    @Option(names = {"-w", "--words"}, paramLabel = "<n>", description = "Words per passphrase (default 6)")
    int words = 6;

    @Option(names = "--sep", paramLabel = "<s>", description = "Word separator (default '-')")
    String separator = "-";

    @Option(names = "--copy", description = "Copy to clipboard instead of printing (implies --count 1)")
    boolean copy;

    @Option(names = "--clear-after", paramLabel = "<s>", description = "Clipboard auto-clear delay, 0 disables (default 20)")
    int clearAfter = 20;

    @Override
    protected Integer run() throws java.io.IOException {
        SecureRandom random = new SecureRandom();
        List<String> results = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            if (passphrase) {
                results.add(PasswordGenerator.passphrase(words, separator, random));
            } else {
                results.add(new String(PasswordGenerator.generate(
                        new PasswordGenerator.Options(length, !noUpper, !noLower, !noDigits, !noSymbols),
                        random)));
            }
        }
        if (copy) {
            copyToClipboard(results.get(0), clearAfter, "generated " + (passphrase ? "passphrase" : "password"));
            return ExitCodes.OK;
        }
        if (global.json) {
            json(Map.of("generated", results));
        } else {
            results.forEach(out()::println);
        }
        return ExitCodes.OK;
    }
}
