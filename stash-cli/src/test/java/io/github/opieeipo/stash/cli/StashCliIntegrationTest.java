// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

/**
 * End-to-end tests through the real picocli command tree, exercising the exit-code contract and
 * the {@code --json} output that the GUI facade depends on. Each invocation unlocks the vault via
 * {@code --passphrase-stdin}, exactly as the GUI does.
 */
class StashCliIntegrationTest {

    private static final String PASS = "test passphrase";

    @TempDir
    Path dir;

    private Path vault;
    private InputStream originalStdin;
    private StringWriter out;
    private StringWriter err;

    @BeforeEach
    void setUp() {
        vault = dir.resolve("vault.stash");
        originalStdin = System.in;
    }

    @AfterEach
    void tearDown() {
        System.setIn(originalStdin);
    }

    /**
     * Runs stash with the given stdin content; the first stdin line is the passphrase.
     * {@code --vault} and {@code --passphrase-stdin} are appended after the command words because
     * the global options are mixed into each leaf command.
     */
    private int stash(String stdin, String... args) {
        System.setIn(new ByteArrayInputStream(stdin.getBytes(StandardCharsets.UTF_8)));
        out = new StringWriter();
        err = new StringWriter();
        CommandLine cmd = StashCli.newCommandLine();
        cmd.setOut(new PrintWriter(out, true));
        cmd.setErr(new PrintWriter(err, true));
        String[] full = new String[args.length + 2];
        System.arraycopy(args, 0, full, 0, args.length);
        full[args.length] = "--vault=" + vault;
        full[args.length + 1] = "--passphrase-stdin";
        return cmd.execute(full);
    }

    private void initVault() {
        assertThat(stash(PASS + "\n", "init")).isZero();
    }

    // ---- lifecycle ------------------------------------------------------------------------

    @Test
    void initThenStatusReportsVault() {
        initVault();
        assertThat(vault).exists();

        int code = stash("", "status", "--json");
        assertThat(code).isZero();
        assertThat(out.toString()).contains("\"exists\":true").contains("argon2id");
    }

    @Test
    void initRefusesToOverwriteExistingVault() {
        initVault();
        assertThat(stash(PASS + "\n", "init")).isEqualTo(ExitCodes.ERROR);
        assertThat(err.toString()).contains("already exists");
    }

    @Test
    void fullEnvVarLifecycle() {
        initVault();

        assertThat(stash(PASS + "\n", "env", "create", "staging", "--desc", "test env")).isZero();
        assertThat(stash(PASS + "\n", "set", "staging", "DB_URL=postgres://localhost/app")).isZero();
        assertThat(stash(PASS + "\n", "set", "staging", "DB_PASSWORD=hunter2", "--secret")).isZero();

        // plain get
        assertThat(stash(PASS + "\n", "get", "staging", "DB_URL")).isZero();
        assertThat(out.toString().trim()).isEqualTo("postgres://localhost/app");

        // secret without --reveal is refused
        assertThat(stash(PASS + "\n", "get", "staging", "DB_PASSWORD")).isEqualTo(ExitCodes.ERROR);

        // secret with --reveal
        assertThat(stash(PASS + "\n", "get", "staging", "DB_PASSWORD", "--reveal")).isZero();
        assertThat(out.toString().trim()).isEqualTo("hunter2");

        // list masks secrets
        assertThat(stash(PASS + "\n", "list", "staging")).isZero();
        assertThat(out.toString()).contains("DB_URL").contains("<secret>").doesNotContain("hunter2");

        // unset, then get → NOT_FOUND
        assertThat(stash(PASS + "\n", "unset", "staging", "DB_URL")).isZero();
        assertThat(stash(PASS + "\n", "get", "staging", "DB_URL")).isEqualTo(ExitCodes.NOT_FOUND);
    }

    @Test
    void setReadsValueFromStdinWhenNoEquals() {
        initVault();
        stash(PASS + "\n", "env", "create", "staging");

        // line 1: passphrase, line 2: the value
        assertThat(stash(PASS + "\nmulti word value\n", "set", "staging", "GREETING")).isZero();
        assertThat(stash(PASS + "\n", "get", "staging", "GREETING")).isZero();
        assertThat(out.toString().trim()).isEqualTo("multi word value");
    }

    // ---- exit-code contract ----------------------------------------------------------------

    @Test
    void wrongPassphraseExitsThree() {
        initVault();
        assertThat(stash("not the passphrase\n", "env", "list")).isEqualTo(ExitCodes.UNLOCK_FAILED);
    }

    @Test
    void missingVaultExitsFour() {
        assertThat(stash(PASS + "\n", "env", "list")).isEqualTo(ExitCodes.VAULT_NOT_FOUND);
    }

    @Test
    void unknownEnvironmentExitsFive() {
        initVault();
        assertThat(stash(PASS + "\n", "get", "nope", "KEY")).isEqualTo(ExitCodes.NOT_FOUND);
    }

    @Test
    void usageErrorExitsTwo() {
        assertThat(stash("", "get")).isEqualTo(ExitCodes.USAGE); // missing required params
    }

    @Test
    void rootWithoutArgsPrintsUsage() {
        StringWriter rootOut = new StringWriter();
        CommandLine cmd = StashCli.newCommandLine();
        cmd.setOut(new PrintWriter(rootOut, true));
        assertThat(cmd.execute()).isZero();
        assertThat(rootOut.toString()).contains("Usage: stash");
    }

    // ---- export ----------------------------------------------------------------------------

    @Test
    void exportShEscapesSingleQuotes() {
        initVault();
        stash(PASS + "\n", "env", "create", "staging");
        stash(PASS + "\n", "set", "staging", "TRICKY=it's a 'quoted' value");

        assertThat(stash(PASS + "\n", "export", "staging")).isZero();
        assertThat(out.toString().trim()).isEqualTo("export TRICKY='it'\\''s a '\\''quoted'\\'' value'");
    }

    @Test
    void exportFormats() {
        initVault();
        stash(PASS + "\n", "env", "create", "staging");
        stash(PASS + "\n", "set", "staging", "A=1");

        assertThat(stash(PASS + "\n", "export", "staging", "--format", "fish")).isZero();
        assertThat(out.toString().trim()).isEqualTo("set -gx A '1'");

        assertThat(stash(PASS + "\n", "export", "staging", "--format", "dotenv")).isZero();
        assertThat(out.toString().trim()).isEqualTo("A=1");

        assertThat(stash(PASS + "\n", "export", "staging", "--format", "json")).isZero();
        assertThat(out.toString().trim()).isEqualTo("{\"A\":\"1\"}");
    }

    // ---- json contract ----------------------------------------------------------------------

    @Test
    void envListJsonIsStable() {
        initVault();
        stash(PASS + "\n", "env", "create", "staging", "--desc", "the staging env");

        assertThat(stash(PASS + "\n", "env", "list", "--json")).isZero();
        assertThat(out.toString().trim())
                .isEqualTo("[{\"name\":\"staging\",\"description\":\"the staging env\",\"entries\":0}]");
    }

    @Test
    void jsonModeWithoutPassphraseSourceFailsCleanly() {
        initVault();
        // No --passphrase-stdin, no console in tests → must error, not hang or prompt.
        System.setIn(new ByteArrayInputStream(new byte[0]));
        StringWriter localErr = new StringWriter();
        CommandLine cmd = StashCli.newCommandLine();
        cmd.setOut(new PrintWriter(new StringWriter(), true));
        cmd.setErr(new PrintWriter(localErr, true));
        int code = cmd.execute("env", "list", "--vault=" + vault, "--json");
        assertThat(code).isEqualTo(ExitCodes.ERROR);
        assertThat(localErr.toString()).contains("--passphrase-stdin");
    }

    // ---- gen -------------------------------------------------------------------------------

    @Test
    void genHonorsLengthAndCount() {
        assertThat(stash("", "gen", "--length", "32", "--count", "3")).isZero();
        String[] lines = out.toString().trim().split("\\R");
        assertThat(lines).hasSize(3);
        for (String line : lines) {
            assertThat(line).hasSize(32);
        }
    }

    @Test
    void genPassphraseMode() {
        assertThat(stash("", "gen", "--passphrase", "--words", "5", "--sep", ".")).isZero();
        assertThat(out.toString().trim().split("\\.")).hasSize(5);
    }

    // ---- cred / note -----------------------------------------------------------------------

    @Test
    void credentialLifecycleWithGeneratedPassword() {
        initVault();
        stash(PASS + "\n", "env", "create", "prod");

        assertThat(stash(PASS + "\n", "cred", "add", "prod", "registry", "--user", "robot",
                "--generate", "--length", "24", "--field", "url=https://reg.example.com")).isZero();
        String[] addLines = out.toString().trim().split("\\R");
        String generated = addLines[addLines.length - 1]; // info line first, password last
        assertThat(generated).hasSize(24);

        assertThat(stash(PASS + "\n", "cred", "get", "prod", "registry", "--reveal", "--field", "password")).isZero();
        assertThat(out.toString().trim()).isEqualTo(generated);

        assertThat(stash(PASS + "\n", "cred", "get", "prod", "registry", "--field", "url")).isZero();
        assertThat(out.toString().trim()).isEqualTo("https://reg.example.com");

        // password withheld without --reveal
        assertThat(stash(PASS + "\n", "cred", "get", "prod", "registry")).isZero();
        assertThat(out.toString()).contains("<secret").doesNotContain(generated);

        assertThat(stash(PASS + "\n", "cred", "rm", "prod", "registry")).isZero();
        assertThat(stash(PASS + "\n", "cred", "get", "prod", "registry")).isEqualTo(ExitCodes.NOT_FOUND);
    }

    @Test
    void notesRoundTrip() {
        initVault();
        stash(PASS + "\n", "env", "create", "prod");

        assertThat(stash(PASS + "\n", "note", "add", "prod", "runbook", "step one: breathe")).isZero();
        assertThat(stash(PASS + "\n", "note", "get", "prod", "runbook")).isZero();
        assertThat(out.toString().trim()).isEqualTo("step one: breathe");
    }

    // ---- passphrase / backup ----------------------------------------------------------------

    @Test
    void changePassphraseViaStdinThenOldStopsWorking() {
        initVault();
        stash(PASS + "\n", "env", "create", "x");

        // stdin contract: line 1 = current passphrase, line 2 = new passphrase
        assertThat(stash(PASS + "\nnew passphrase\n", "change-passphrase")).isZero();

        assertThat(stash(PASS + "\n", "env", "list")).isEqualTo(ExitCodes.UNLOCK_FAILED);
        assertThat(stash("new passphrase\n", "env", "list")).isZero();
    }

    @Test
    void backupAndRestoreRoundTrip() throws Exception {
        initVault();
        stash(PASS + "\n", "env", "create", "keepme");

        Path backup = dir.resolve("vault.backup");
        assertThat(stash("", "backup", "--out", backup.toString())).isZero();
        assertThat(backup).exists();

        // destroy the vault, then restore
        Files.delete(vault);
        assertThat(stash("", "restore", "--from", backup.toString())).isZero();
        assertThat(stash(PASS + "\n", "env", "list")).isZero();
        assertThat(out.toString()).contains("keepme");
    }

    @Test
    void restoreRefusesNonVaultFile() throws Exception {
        Path bogus = dir.resolve("bogus");
        Files.writeString(bogus, "not a vault, definitely long enough to not be a length problem.......");
        assertThat(stash("", "restore", "--from", bogus.toString())).isEqualTo(ExitCodes.ERROR);
        assertThat(err.toString()).contains("not a valid Stash vault");
    }

    // ---- run -------------------------------------------------------------------------------

    @Test
    void runInjectsEnvVarsAndPropagatesExitCode() {
        initVault();
        stash(PASS + "\n", "env", "create", "staging");
        stash(PASS + "\n", "set", "staging", "STASH_TEST_VALUE=expected");

        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        String[] match = windows
                ? new String[] {"cmd", "/c", "if \"%STASH_TEST_VALUE%\"==\"expected\" (exit 0) else (exit 7)"}
                : new String[] {"sh", "-c", "[ \"$STASH_TEST_VALUE\" = expected ] || exit 7"};
        String[] mismatch = windows
                ? new String[] {"cmd", "/c", "if \"%STASH_TEST_VALUE%\"==\"other\" (exit 0) else (exit 7)"}
                : new String[] {"sh", "-c", "[ \"$STASH_TEST_VALUE\" = other ] || exit 7"};

        // run needs `--` before the child command, so options must come before it — invoke directly.
        assertThat(runStash(match)).isZero();
        assertThat(runStash(mismatch)).isEqualTo(7);
    }

    /** stash run -e staging --vault ... --passphrase-stdin -- <child command>. */
    private int runStash(String[] child) {
        System.setIn(new ByteArrayInputStream((PASS + "\n").getBytes(StandardCharsets.UTF_8)));
        CommandLine cmd = StashCli.newCommandLine();
        cmd.setOut(new PrintWriter(new StringWriter(), true));
        cmd.setErr(new PrintWriter(new StringWriter(), true));
        String[] pre = {"run", "-e", "staging", "--vault=" + vault, "--passphrase-stdin", "--"};
        String[] full = new String[pre.length + child.length];
        System.arraycopy(pre, 0, full, 0, pre.length);
        System.arraycopy(child, 0, full, pre.length, child.length);
        return cmd.execute(full);
    }
}
