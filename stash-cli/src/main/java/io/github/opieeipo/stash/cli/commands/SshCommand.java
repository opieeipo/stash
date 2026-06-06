// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.CliException;
import io.github.opieeipo.stash.cli.ExitCodes;
import io.github.opieeipo.stash.cli.VaultCommand;
import io.github.opieeipo.stash.core.model.KeyAlgo;
import io.github.opieeipo.stash.core.model.SshKey;
import io.github.opieeipo.stash.core.ssh.SshKeys;
import io.github.opieeipo.stash.core.vault.UnlockedVault;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

@Command(
        name = "ssh",
        description = "Manage SSH keys: generate, import, export, and load into ssh-agent.",
        subcommands = {
            SshCommand.Gen.class,
            SshCommand.Add.class,
            SshCommand.ListKeys.class,
            SshCommand.Export.class,
            SshCommand.Load.class,
            SshCommand.Remove.class
        })
public final class SshCommand {

    static SshKey requireKey(UnlockedVault unlocked, String envName, String id) {
        return VaultCommand.requireEnvironment(unlocked.vault(), envName)
                .entry(SshKey.class, id)
                .orElseThrow(() -> new CliException(
                        "no ssh key '" + id + "' in environment '" + envName + "'", ExitCodes.NOT_FOUND));
    }

    /** Writes a private key file with owner-only permissions, refusing to overwrite. */
    static void writePrivateKeyFile(Path path, byte[] pem) throws IOException {
        if (Files.exists(path)) {
            throw new CliException("refusing to overwrite existing file " + path);
        }
        if (path.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.createFile(path, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            Files.write(path, pem, StandardOpenOption.TRUNCATE_EXISTING);
        } else {
            Files.write(path, pem, StandardOpenOption.CREATE_NEW);
        }
    }

    @Command(name = "gen", description = "Generate a new SSH keypair into the vault.")
    public static final class Gen extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Parameters(index = "1", paramLabel = "<id>")
        String id;

        @Option(names = "--algo", paramLabel = "<algo>", description = "ed25519 (default), rsa-3072, rsa-4096")
        String algo = "ed25519";

        @Option(names = {"-C", "--comment"}, paramLabel = "<text>", description = "Key comment")
        String comment;

        @Override
        protected Integer run() throws IOException {
            KeyAlgo keyAlgo = switch (algo.toLowerCase(java.util.Locale.ROOT)) {
                case "ed25519" -> KeyAlgo.ED25519;
                case "rsa-3072", "rsa3072" -> KeyAlgo.RSA_3072;
                case "rsa-4096", "rsa4096" -> KeyAlgo.RSA_4096;
                default -> throw new CliException("unknown algorithm '" + algo + "' (ed25519, rsa-3072, rsa-4096)");
            };
            String effectiveComment = comment != null ? comment : id + "@stash";
            SshKey key = SshKeys.generate(id, keyAlgo, effectiveComment, new SecureRandom());
            updateVault(vault -> {
                var env = requireEnvironment(vault, envName);
                if (env.entry(SshKey.class, id).isPresent()) {
                    throw new CliException("ssh key '" + id + "' already exists in '" + envName + "'");
                }
                return vault.withEnvironment(env.withEntry(key), now());
            });
            if (global.json) {
                json(Map.of(
                        "environment", envName,
                        "key", id,
                        "algo", keyAlgo.name(),
                        "publicKey", key.publicKeyOpenssh(),
                        "generated", true));
            } else {
                info("Generated " + algo + " key '" + id + "' in '" + envName + "'");
                out().println(key.publicKeyOpenssh());
            }
            return ExitCodes.OK;
        }
    }

    @Command(name = "add", description = "Import an existing (unencrypted) private key file into the vault.")
    public static final class Add extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Parameters(index = "1", paramLabel = "<id>")
        String id;

        @Option(names = "--private", required = true, paramLabel = "<file>", description = "Private key PEM file")
        Path privateKeyFile;

        @Option(names = {"-C", "--comment"}, paramLabel = "<text>", description = "Key comment")
        String comment;

        @Override
        protected Integer run() throws IOException {
            byte[] pem = Files.readAllBytes(privateKeyFile);
            SshKey key = SshKeys.fromPrivateKeyPem(id, pem, comment == null ? "" : comment);
            updateVault(vault -> {
                var env = requireEnvironment(vault, envName);
                return vault.withEnvironment(env.withEntry(key), now());
            });
            if (global.json) {
                json(Map.of("environment", envName, "key", id, "algo", key.algo().name(), "added", true));
            } else {
                info("Imported " + key.algo() + " key '" + id + "' into '" + envName
                        + "' (the original file is untouched — consider deleting it)");
            }
            return ExitCodes.OK;
        }
    }

    @Command(name = "list", description = "List SSH keys in an environment.")
    public static final class ListKeys extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Override
        protected Integer run() throws IOException {
            try (UnlockedVault unlocked = openVault()) {
                List<SshKey> keys = requireEnvironment(unlocked.vault(), envName).entries(SshKey.class);
                if (global.json) {
                    json(keys.stream()
                            .map(k -> Map.of("key", k.key(), "algo", k.algo().name(), "comment", k.comment()))
                            .toList());
                } else if (keys.isEmpty()) {
                    info("No ssh keys in '" + envName + "'");
                } else {
                    for (SshKey k : keys) {
                        out().printf("%-24s %-9s %s%n", k.key(), k.algo(), k.comment());
                    }
                }
            }
            return ExitCodes.OK;
        }
    }

    @Command(name = "export", description = "Print the public key, or write the private key to a file.")
    public static final class Export extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Parameters(index = "1", paramLabel = "<id>")
        String id;

        @Option(names = "--private", description = "Export the private key (requires --out)")
        boolean exportPrivate;

        @Option(names = {"-o", "--out"}, paramLabel = "<file>", description = "Output file (private keys: created 600)")
        Path outFile;

        @Override
        protected Integer run() throws IOException {
            try (UnlockedVault unlocked = openVault()) {
                SshKey key = requireKey(unlocked, envName, id);
                if (exportPrivate) {
                    if (outFile == null) {
                        throw new CliException("--private requires --out <file>; private keys are not printed");
                    }
                    writePrivateKeyFile(outFile, key.privateKeyOpenssh());
                    if (global.json) {
                        json(Map.of("key", id, "privateKeyFile", outFile.toString(), "exported", true));
                    } else {
                        info("Wrote private key to " + outFile + " (mode 600)");
                    }
                } else if (outFile != null) {
                    Files.writeString(outFile, key.publicKeyOpenssh() + System.lineSeparator());
                    if (global.json) {
                        json(Map.of("key", id, "publicKeyFile", outFile.toString(), "exported", true));
                    } else {
                        info("Wrote public key to " + outFile);
                    }
                } else if (global.json) {
                    json(Map.of("key", id, "publicKey", key.publicKeyOpenssh()));
                } else {
                    out().println(key.publicKeyOpenssh());
                }
            }
            return ExitCodes.OK;
        }
    }

    @Command(
            name = "load",
            description = "Load the private key into the running ssh-agent (via 'ssh-add -'). "
                    + "The key goes to the agent's memory only, never to disk.")
    public static final class Load extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Parameters(index = "1", paramLabel = "<id>")
        String id;

        @Option(names = "--ttl", paramLabel = "<seconds>", description = "Auto-remove from the agent after this long")
        Integer ttlSeconds;

        @Override
        protected Integer run() throws IOException {
            byte[] pem;
            try (UnlockedVault unlocked = openVault()) {
                pem = requireKey(unlocked, envName, id).privateKeyOpenssh();
            }
            boolean windows = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
            if (!windows && System.getenv("SSH_AUTH_SOCK") == null) {
                throw new CliException("no ssh-agent running (SSH_AUTH_SOCK is not set)");
            }
            List<String> cmd = ttlSeconds != null
                    ? List.of("ssh-add", "-t", String.valueOf(ttlSeconds), "-")
                    : List.of("ssh-add", "-");
            Process process = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            try (OutputStream stdin = process.getOutputStream()) {
                stdin.write(pem);
            }
            String output;
            int exit;
            try {
                output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                exit = process.waitFor();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CliException("interrupted while waiting for ssh-add");
            }
            if (exit != 0) {
                throw new CliException("ssh-add failed: " + output);
            }
            if (global.json) {
                json(Map.of("key", id, "loaded", true, "ttl", ttlSeconds == null ? 0 : ttlSeconds));
            } else {
                info("Loaded '" + id + "' into ssh-agent" + (ttlSeconds != null ? " (expires in " + ttlSeconds + "s)" : ""));
            }
            return ExitCodes.OK;
        }
    }

    @Command(name = "rm", description = "Remove an SSH key from the vault.")
    public static final class Remove extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Parameters(index = "1", paramLabel = "<id>")
        String id;

        @Override
        protected Integer run() throws IOException {
            updateVault(vault -> {
                var env = requireEnvironment(vault, envName);
                if (env.entry(SshKey.class, id).isEmpty()) {
                    throw new CliException(
                            "no ssh key '" + id + "' in environment '" + envName + "'", ExitCodes.NOT_FOUND);
                }
                return vault.withEnvironment(env.withoutEntry(SshKey.class, id), now());
            });
            if (global.json) {
                json(Map.of("key", id, "removed", true));
            } else {
                info("Removed ssh key '" + id + "'");
            }
            return ExitCodes.OK;
        }
    }
}
