// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.CliException;
import io.github.opieeipo.stash.cli.ExitCodes;
import io.github.opieeipo.stash.cli.VaultCommand;
import io.github.opieeipo.stash.core.gen.PasswordGenerator;
import io.github.opieeipo.stash.core.model.Credential;
import io.github.opieeipo.stash.core.vault.UnlockedVault;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

@Command(
        name = "cred",
        description = "Manage credentials (username/password plus extra fields).",
        subcommands = {
            CredCommand.Add.class,
            CredCommand.Get.class,
            CredCommand.ListCreds.class,
            CredCommand.Remove.class
        })
public final class CredCommand {

    @Command(name = "add", description = "Add or replace a credential.")
    public static final class Add extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Parameters(index = "1", paramLabel = "<id>")
        String id;

        @Option(names = {"-u", "--user"}, paramLabel = "<username>", description = "Username")
        String username;

        @Option(
                names = "--password-stdin",
                description = "Read the password from stdin (after the passphrase line, if both)")
        boolean passwordStdin;

        @Option(names = "--generate", description = "Generate a random password instead of prompting")
        boolean generate;

        @Option(names = "--length", paramLabel = "<n>", description = "Generated password length (default 20)")
        int length = 20;

        @Option(
                names = "--field",
                paramLabel = "<k=v>",
                description = "Extra field, repeatable (e.g. --field url=https://...)")
        Map<String, String> fields = new LinkedHashMap<>();

        @Override
        protected Integer run() throws IOException {
            final String[] generated = {null};
            updateVault(vault -> {
                var env = requireEnvironment(vault, envName);
                String password = resolvePassword(generated);
                return vault.withEnvironment(
                        env.withEntry(new Credential(id, username, password, fields)), now());
            });

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("environment", envName);
            result.put("credential", id);
            result.put("added", true);
            if (generated[0] != null) {
                result.put("generatedPassword", generated[0]);
            }
            if (global.json) {
                json(result);
            } else {
                info("Stored credential '" + id + "' in '" + envName + "'");
                if (generated[0] != null) {
                    out().println(generated[0]);
                }
            }
            return ExitCodes.OK;
        }

        private String resolvePassword(String[] generated) {
            if (generate) {
                generated[0] = new String(PasswordGenerator.generate(
                        new PasswordGenerator.Options(length, true, true, true, true), new SecureRandom()));
                return generated[0];
            }
            if (passwordStdin) {
                try {
                    return stdinLine();
                } catch (IOException e) {
                    throw new CliException("could not read password from stdin");
                }
            }
            java.io.Console console = System.console();
            if (console == null) {
                throw new CliException("no console; use --password-stdin or --generate");
            }
            char[] pw = console.readPassword("Password for '%s': ", id);
            if (pw == null) {
                throw new CliException("no password supplied");
            }
            return new String(pw);
        }
    }

    @Command(name = "get", description = "Show a credential. The password requires --reveal.")
    public static final class Get extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Parameters(index = "1", paramLabel = "<id>")
        String id;

        @Option(names = "--reveal", description = "Include the password")
        boolean reveal;

        @Option(names = "--field", paramLabel = "<name>", description = "Print only this field's value")
        String field;

        @Option(names = "--copy", description = "Copy the password to the clipboard instead of printing")
        boolean copy;

        @Option(names = "--clear-after", paramLabel = "<s>", description = "Clipboard auto-clear delay, 0 disables (default 20)")
        int clearAfter = 20;

        @Override
        protected Integer run() throws IOException {
            try (UnlockedVault unlocked = openVault()) {
                Credential cred = requireEnvironment(unlocked.vault(), envName)
                        .entry(Credential.class, id)
                        .orElseThrow(() -> new CliException(
                                "no credential '" + id + "' in environment '" + envName + "'", ExitCodes.NOT_FOUND));

                if (copy) {
                    copyToClipboard(cred.password(), clearAfter, "password for '" + id + "'");
                    return ExitCodes.OK;
                }

                if (field != null) {
                    String value = switch (field) {
                        case "username" -> cred.username();
                        case "password" -> {
                            if (!reveal) {
                                throw new CliException("pass --reveal to print the password");
                            }
                            yield cred.password();
                        }
                        default -> {
                            String v = cred.fields().get(field);
                            if (v == null) {
                                throw new CliException("no field '" + field + "'", ExitCodes.NOT_FOUND);
                            }
                            yield v;
                        }
                    };
                    if (global.json) {
                        json(Map.of("credential", id, "field", field, "value", value));
                    } else {
                        out().println(value);
                    }
                    return ExitCodes.OK;
                }

                Map<String, Object> result = new LinkedHashMap<>();
                result.put("credential", id);
                result.put("username", cred.username());
                result.put("password", reveal ? cred.password() : "<secret>");
                result.put("fields", cred.fields());
                if (global.json) {
                    json(result);
                } else {
                    out().println("username: " + cred.username());
                    out().println("password: " + (reveal ? cred.password() : "<secret; use --reveal>"));
                    cred.fields().forEach((k, v) -> out().println(k + ": " + v));
                }
            }
            return ExitCodes.OK;
        }
    }

    @Command(name = "list", description = "List credential ids in an environment.")
    public static final class ListCreds extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Override
        protected Integer run() throws IOException {
            try (UnlockedVault unlocked = openVault()) {
                List<Credential> creds = requireEnvironment(unlocked.vault(), envName).entries(Credential.class);
                if (global.json) {
                    json(creds.stream()
                            .map(c -> Map.of("key", c.key(), "username", c.username(), "fields", c.fields().keySet()))
                            .toList());
                } else if (creds.isEmpty()) {
                    info("No credentials in '" + envName + "'");
                } else {
                    for (Credential c : creds) {
                        out().printf("%-32s %s%n", c.key(), c.username());
                    }
                }
            }
            return ExitCodes.OK;
        }
    }

    @Command(name = "rm", description = "Remove a credential.")
    public static final class Remove extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Parameters(index = "1", paramLabel = "<id>")
        String id;

        @Override
        protected Integer run() throws IOException {
            updateVault(vault -> {
                var env = requireEnvironment(vault, envName);
                if (env.entry(Credential.class, id).isEmpty()) {
                    throw new CliException(
                            "no credential '" + id + "' in environment '" + envName + "'", ExitCodes.NOT_FOUND);
                }
                return vault.withEnvironment(env.withoutEntry(Credential.class, id), now());
            });
            if (global.json) {
                json(Map.of("credential", id, "removed", true));
            } else {
                info("Removed credential '" + id + "'");
            }
            return ExitCodes.OK;
        }
    }
}
