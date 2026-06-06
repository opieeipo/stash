// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.CliException;
import io.github.opieeipo.stash.cli.ExitCodes;
import io.github.opieeipo.stash.cli.VaultCommand;
import io.github.opieeipo.stash.core.model.Credential;
import io.github.opieeipo.stash.core.model.EnvVar;
import io.github.opieeipo.stash.core.model.Environment;
import io.github.opieeipo.stash.core.model.FileBlob;
import io.github.opieeipo.stash.core.model.Note;
import io.github.opieeipo.stash.core.model.SshKey;
import io.github.opieeipo.stash.core.vault.UnlockedVault;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

@Command(
        name = "env",
        description = "Manage environments.",
        subcommands = {
            EnvCommand.Create.class,
            EnvCommand.ListEnvs.class,
            EnvCommand.Show.class,
            EnvCommand.Remove.class,
            EnvCommand.Rename.class
        })
public final class EnvCommand {

    @Command(name = "create", description = "Create a new environment.")
    public static final class Create extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<name>")
        String name;

        @Option(names = {"-d", "--desc"}, paramLabel = "<text>", description = "Description")
        String description;

        @Override
        protected Integer run() throws IOException {
            updateVault(vault -> {
                if (vault.environment(name).isPresent()) {
                    throw new CliException("environment '" + name + "' already exists");
                }
                return vault.withEnvironment(Environment.create(name, description), now());
            });
            if (global.json) {
                json(Map.of("environment", name, "created", true));
            } else {
                info("Created environment '" + name + "'");
            }
            return ExitCodes.OK;
        }
    }

    @Command(name = "list", description = "List environments.")
    public static final class ListEnvs extends VaultCommand {

        @Override
        protected Integer run() throws IOException {
            try (UnlockedVault unlocked = openVault()) {
                List<Map<String, Object>> envs = unlocked.vault().environments().stream()
                        .map(e -> {
                            Map<String, Object> m = new LinkedHashMap<>();
                            m.put("name", e.name());
                            m.put("description", e.description());
                            m.put("entries", e.entries().size());
                            return m;
                        })
                        .toList();
                if (global.json) {
                    json(envs);
                } else if (envs.isEmpty()) {
                    info("No environments yet (use 'stash env create <name>')");
                } else {
                    for (Map<String, Object> e : envs) {
                        out().printf("%-24s %3d entries  %s%n", e.get("name"), e.get("entries"), e.get("description"));
                    }
                }
            }
            return ExitCodes.OK;
        }
    }

    @Command(name = "show", description = "Show one environment. Secret values are redacted unless --reveal.")
    public static final class Show extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<name>")
        String name;

        @Option(names = "--reveal", description = "Include secret values in the output")
        boolean reveal;

        @Override
        protected Integer run() throws IOException {
            try (UnlockedVault unlocked = openVault()) {
                Environment env = requireEnvironment(unlocked.vault(), name);

                Map<String, Object> result = new LinkedHashMap<>();
                result.put("name", env.name());
                result.put("description", env.description());
                result.put("connection", Map.of(
                        "hosts", env.connection().hosts().stream()
                                .map(h -> h.username().isEmpty()
                                        ? h.host() + ":" + h.port()
                                        : h.username() + "@" + h.host() + ":" + h.port())
                                .toList(),
                        "urls", env.connection().urls(),
                        "extra", env.connection().extra()));
                result.put("env", env.entries(EnvVar.class).stream()
                        .map(v -> Map.of(
                                "key", v.key(),
                                "value", !v.secret() || reveal ? v.value() : "<secret>",
                                "secret", v.secret()))
                        .toList());
                result.put("credentials", env.entries(Credential.class).stream()
                        .map(c -> Map.of(
                                "key", c.key(),
                                "username", c.username(),
                                "password", reveal ? c.password() : "<secret>",
                                "fields", c.fields()))
                        .toList());
                result.put("notes", env.entries(Note.class).stream().map(Note::key).toList());
                result.put("files", env.entries(FileBlob.class).stream()
                        .map(f -> Map.<String, Object>of("key", f.key(), "filename", f.filename(), "bytes", f.content().length))
                        .toList());
                result.put("sshKeys", env.entries(SshKey.class).stream()
                        .map(k -> Map.of("key", k.key(), "algo", k.algo().name(), "comment", k.comment()))
                        .toList());

                if (global.json) {
                    json(result);
                } else {
                    out().println(env.name() + (env.description().isEmpty() ? "" : " — " + env.description()));
                    printSection("env vars", (List<?>) result.get("env"));
                    printSection("credentials", (List<?>) result.get("credentials"));
                    printSection("notes", (List<?>) result.get("notes"));
                    printSection("files", (List<?>) result.get("files"));
                    printSection("ssh keys", (List<?>) result.get("sshKeys"));
                }
            }
            return ExitCodes.OK;
        }

        private void printSection(String title, List<?> items) {
            if (!items.isEmpty()) {
                out().println("  " + title + ":");
                for (Object item : items) {
                    out().println("    " + item);
                }
            }
        }
    }

    @Command(name = "rm", description = "Delete an environment and everything in it.")
    public static final class Remove extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<name>")
        String name;

        @Option(names = {"-f", "--force"}, description = "Do not ask for confirmation")
        boolean force;

        @Override
        protected Integer run() throws IOException {
            if (!force && !confirmInteractively()) {
                throw new CliException("refusing to delete '" + name + "' without --force");
            }
            updateVault(vault -> {
                requireEnvironment(vault, name);
                return vault.withoutEnvironment(name, now());
            });
            if (global.json) {
                json(Map.of("environment", name, "removed", true));
            } else {
                info("Removed environment '" + name + "'");
            }
            return ExitCodes.OK;
        }

        private boolean confirmInteractively() {
            java.io.Console console = System.console();
            if (console == null || global.json) {
                return false;
            }
            String answer = console.readLine("Delete environment '%s' and all its entries? [y/N] ", name);
            return answer != null && answer.trim().equalsIgnoreCase("y");
        }
    }

    @Command(name = "rename", description = "Rename an environment.")
    public static final class Rename extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<old>")
        String oldName;

        @Parameters(index = "1", paramLabel = "<new>")
        String newName;

        @Override
        protected Integer run() throws IOException {
            updateVault(vault -> {
                Environment env = requireEnvironment(vault, oldName);
                if (vault.environment(newName).isPresent()) {
                    throw new CliException("environment '" + newName + "' already exists");
                }
                return vault.withoutEnvironment(oldName, now()).withEnvironment(env.renamed(newName), now());
            });
            if (global.json) {
                json(Map.of("from", oldName, "to", newName, "renamed", true));
            } else {
                info("Renamed '" + oldName + "' to '" + newName + "'");
            }
            return ExitCodes.OK;
        }
    }
}
