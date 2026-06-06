// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli.commands;

import io.github.opieeipo.stash.cli.CliException;
import io.github.opieeipo.stash.cli.ExitCodes;
import io.github.opieeipo.stash.cli.VaultCommand;
import io.github.opieeipo.stash.core.model.FileBlob;
import io.github.opieeipo.stash.core.vault.UnlockedVault;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

@Command(
        name = "file",
        description = "Store config files (kubeconfig, .npmrc, certs, ...) encrypted in the vault.",
        subcommands = {
            FileCommand.Add.class,
            FileCommand.Get.class,
            FileCommand.ListFiles.class,
            FileCommand.Remove.class
        })
public final class FileCommand {

    @Command(name = "add", description = "Add or replace a file in the vault.")
    public static final class Add extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Parameters(index = "1", paramLabel = "<id>")
        String id;

        @Option(names = "--path", required = true, paramLabel = "<file>", description = "File to store")
        Path path;

        @Option(names = "--type", paramLabel = "<mime>", description = "Content type (best-effort probed by default)")
        String contentType;

        @Override
        protected Integer run() throws IOException {
            if (!Files.isRegularFile(path)) {
                throw new CliException("not a file: " + path, ExitCodes.NOT_FOUND);
            }
            byte[] content = Files.readAllBytes(path);
            if (content.length > FileBlob.SOFT_LIMIT_BYTES) {
                err().println("warning: " + path.getFileName() + " is "
                        + (content.length / 1024) + " KiB; the vault is intended for KB-scale config files");
            }
            String type = contentType != null ? contentType : probe(path);
            FileBlob blob = new FileBlob(id, path.getFileName().toString(), type, content);
            updateVault(vault -> {
                var env = requireEnvironment(vault, envName);
                return vault.withEnvironment(env.withEntry(blob), now());
            });
            if (global.json) {
                json(Map.of("environment", envName, "file", id, "bytes", content.length, "added", true));
            } else {
                info("Stored '" + path.getFileName() + "' as '" + id + "' (" + content.length + " bytes)");
            }
            return ExitCodes.OK;
        }

        private static String probe(Path path) {
            try {
                String probed = Files.probeContentType(path);
                return probed != null ? probed : "application/octet-stream";
            } catch (IOException e) {
                return "application/octet-stream";
            }
        }
    }

    @Command(name = "get", description = "Write a stored file back out (or to stdout).")
    public static final class Get extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Parameters(index = "1", paramLabel = "<id>")
        String id;

        @Option(names = {"-o", "--out"}, paramLabel = "<path>", description = "Output file (created 600)")
        Path outFile;

        @Option(names = "--stdout", description = "Write raw content to stdout instead")
        boolean toStdout;

        @Override
        protected Integer run() throws IOException {
            if ((outFile == null) == !toStdout) {
                throw new CliException("choose exactly one of --out <path> or --stdout");
            }
            try (UnlockedVault unlocked = openVault()) {
                FileBlob blob = requireEnvironment(unlocked.vault(), envName)
                        .entry(FileBlob.class, id)
                        .orElseThrow(() -> new CliException(
                                "no file '" + id + "' in environment '" + envName + "'", ExitCodes.NOT_FOUND));
                if (toStdout) {
                    // Raw bytes — bypass the PrintWriter to avoid charset mangling.
                    System.out.write(blob.content());
                    System.out.flush();
                } else {
                    if (Files.exists(outFile)) {
                        throw new CliException("refusing to overwrite existing file " + outFile);
                    }
                    if (outFile.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                        Files.createFile(outFile,
                                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
                        Files.write(outFile, blob.content(), StandardOpenOption.TRUNCATE_EXISTING);
                    } else {
                        Files.write(outFile, blob.content(), StandardOpenOption.CREATE_NEW);
                    }
                    if (global.json) {
                        json(Map.of("file", id, "out", outFile.toString(), "bytes", blob.content().length));
                    } else {
                        info("Wrote '" + id + "' to " + outFile + " (" + blob.content().length + " bytes, mode 600)");
                    }
                }
            }
            return ExitCodes.OK;
        }
    }

    @Command(name = "list", description = "List files stored in an environment.")
    public static final class ListFiles extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Override
        protected Integer run() throws IOException {
            try (UnlockedVault unlocked = openVault()) {
                List<FileBlob> files = requireEnvironment(unlocked.vault(), envName).entries(FileBlob.class);
                if (global.json) {
                    json(files.stream()
                            .map(f -> Map.<String, Object>of(
                                    "key", f.key(),
                                    "filename", f.filename(),
                                    "contentType", f.contentType(),
                                    "bytes", f.content().length))
                            .toList());
                } else if (files.isEmpty()) {
                    info("No files in '" + envName + "'");
                } else {
                    for (FileBlob f : files) {
                        out().printf("%-24s %-28s %8d bytes  %s%n",
                                f.key(), f.filename(), f.content().length, f.contentType());
                    }
                }
            }
            return ExitCodes.OK;
        }
    }

    @Command(name = "rm", description = "Remove a file from the vault.")
    public static final class Remove extends VaultCommand {

        @Parameters(index = "0", paramLabel = "<environment>")
        String envName;

        @Parameters(index = "1", paramLabel = "<id>")
        String id;

        @Override
        protected Integer run() throws IOException {
            updateVault(vault -> {
                var env = requireEnvironment(vault, envName);
                if (env.entry(FileBlob.class, id).isEmpty()) {
                    throw new CliException(
                            "no file '" + id + "' in environment '" + envName + "'", ExitCodes.NOT_FOUND);
                }
                return vault.withEnvironment(env.withoutEntry(FileBlob.class, id), now());
            });
            if (global.json) {
                json(Map.of("file", id, "removed", true));
            } else {
                info("Removed file '" + id + "'");
            }
            return ExitCodes.OK;
        }
    }
}
