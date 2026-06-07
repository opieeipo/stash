// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.gui.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Runs the stash CLI as a subprocess. This is the GUI's entire access path to the vault — the
 * GUI links no crypto and never reads the vault file itself.
 *
 * <p>The passphrase travels on the child's stdin (line 1), never argv. Secret <em>values</em>
 * also travel via stdin where the CLI supports it (bare-KEY `set`, `--password-stdin`, note
 * bodies), so secrets are never visible in a process listing.
 */
public final class StashCliClient {

    /** Exit codes mirrored from the CLI contract (io.github.opieeipo.stash.cli.ExitCodes). */
    public static final int EXIT_UNLOCK_FAILED = 3;
    public static final int EXIT_VAULT_NOT_FOUND = 4;
    public static final int EXIT_NOT_FOUND = 5;

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final long TIMEOUT_SECONDS = 60;

    private final List<String> commandPrefix;

    public StashCliClient(List<String> commandPrefix) {
        this.commandPrefix = List.copyOf(commandPrefix);
    }

    /**
     * Locates the CLI: {@code -Dstash.cli.jar} / {@code $STASH_CLI_JAR} → a CLI fat jar bundled
     * next to this jar (the jpackage app image case) → {@code stash} on PATH → a dev-build fat
     * jar under ./stash-cli/build/libs.
     */
    public static StashCliClient resolve() {
        String jar = System.getProperty("stash.cli.jar", System.getenv("STASH_CLI_JAR"));
        if (jar != null && !jar.isBlank()) {
            return new StashCliClient(List.of(javaBinary(), "-jar", jar));
        }
        Path bundled = bundledCliJar();
        if (bundled != null) {
            return new StashCliClient(List.of(javaBinary(), "-jar", bundled.toString()));
        }
        String onPath = findOnPath("stash");
        if (onPath != null) {
            return new StashCliClient(List.of(onPath));
        }
        Path devLibs = Path.of("stash-cli", "build", "libs");
        if (Files.isDirectory(devLibs)) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(devLibs, "stash-*-all.jar")) {
                for (Path candidate : stream) {
                    return new StashCliClient(List.of(javaBinary(), "-jar", candidate.toAbsolutePath().toString()));
                }
            } catch (IOException ignored) {
                // fall through
            }
        }
        throw new IllegalStateException(
                "stash CLI not found. Set -Dstash.cli.jar=/path/to/stash-all.jar or put 'stash' on PATH.");
    }

    /** Result of one CLI invocation. */
    public record Result(int exitCode, String stdout, String stderr) {

        public boolean ok() {
            return exitCode == 0;
        }

        public JsonNode json() {
            try {
                return MAPPER.readTree(stdout);
            } catch (IOException e) {
                throw new UncheckedIOException("CLI did not return valid JSON: " + stdout, e);
            }
        }
    }

    /** Signals a non-zero CLI exit, carrying the contract exit code and stderr. */
    public static final class CliCallException extends RuntimeException {

        private final int exitCode;

        CliCallException(int exitCode, String stderr) {
            super(stderr.isBlank() ? "stash exited with code " + exitCode : stderr.replaceFirst("^error: ", ""));
            this.exitCode = exitCode;
        }

        public int exitCode() {
            return exitCode;
        }
    }

    /**
     * Runs {@code stash <args> --json [--vault <vault>] [--passphrase-stdin]}.
     *
     * @param stdinLines written to the child's stdin in order (passphrase first, when present)
     */
    public Result run(Path vault, boolean passphraseStdin, List<String> args, List<String> stdinLines) {
        List<String> command = new ArrayList<>(commandPrefix);
        command.addAll(args);
        command.add("--json");
        if (vault != null) {
            command.add("--vault=" + vault);
        }
        if (passphraseStdin) {
            command.add("--passphrase-stdin");
        }
        try {
            Process process = new ProcessBuilder(command).start();
            try (OutputStream stdin = process.getOutputStream()) {
                for (String line : stdinLines) {
                    stdin.write(line.getBytes(StandardCharsets.UTF_8));
                    stdin.write('\n');
                }
            }
            // Drain stderr on a separate thread so neither pipe buffer can deadlock us.
            var stderrFuture = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try {
                    return new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
                } catch (IOException e) {
                    return "";
                }
            });
            String stdout = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new CliCallException(1, "stash timed out after " + TIMEOUT_SECONDS + "s");
            }
            return new Result(process.exitValue(), stdout.stripTrailing(), stderrFuture.join());
        } catch (IOException e) {
            throw new CliCallException(1, "could not run stash: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CliCallException(1, "interrupted while running stash");
        }
    }

    /** As {@link #run} but throws {@link CliCallException} on non-zero exit and parses JSON. */
    public JsonNode runJson(Path vault, boolean passphraseStdin, List<String> args, List<String> stdinLines) {
        Result result = run(vault, passphraseStdin, args, stdinLines);
        if (!result.ok()) {
            throw new CliCallException(result.exitCode(), result.stderr().strip());
        }
        return result.stdout().isBlank() ? MAPPER.nullNode() : result.json();
    }

    /** In a jpackage app image the CLI fat jar ships in the same directory as this jar. */
    private static Path bundledCliJar() {
        try {
            Path ownJar = Path.of(StashCliClient.class
                    .getProtectionDomain()
                    .getCodeSource()
                    .getLocation()
                    .toURI());
            if (!Files.isRegularFile(ownJar) || ownJar.getParent() == null) {
                return null;
            }
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(ownJar.getParent(), "stash-*-all.jar")) {
                for (Path candidate : stream) {
                    return candidate.toAbsolutePath();
                }
            }
        } catch (Exception e) {
            // running from classes dir, or an exotic classloader — fall through to other strategies
        }
        return null;
    }

    private static String javaBinary() {
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        return Path.of(System.getProperty("java.home"), "bin", windows ? "java.exe" : "java").toString();
    }

    private static String findOnPath(String tool) {
        String path = System.getenv("PATH");
        if (path == null) {
            return null;
        }
        for (String dir : path.split(java.io.File.pathSeparator)) {
            Path candidate = Path.of(dir, tool);
            if (Files.isExecutable(candidate)) {
                return candidate.toString();
            }
        }
        return null;
    }
}
