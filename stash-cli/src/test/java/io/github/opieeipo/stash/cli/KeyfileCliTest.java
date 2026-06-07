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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

/** Keyfile (second factor) flows through the CLI. */
class KeyfileCliTest {

    private static final String PASS = "test passphrase";

    @TempDir
    Path dir;

    private Path vault;
    private Path keyfile;
    private InputStream originalStdin;
    private StringWriter out;
    private StringWriter err;

    @BeforeEach
    void setUp() {
        vault = dir.resolve("vault.stash");
        keyfile = dir.resolve("usb-stick").resolve("stash.key");
        originalStdin = System.in;
    }

    @AfterEach
    void tearDown() {
        System.setIn(originalStdin);
    }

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

    @Test
    void initGeneratesKeyfileAndEnforcesIt() throws Exception {
        Files.createDirectories(keyfile.getParent());

        // init generates the keyfile when it doesn't exist, and warns about loss
        assertThat(stash(PASS + "\n", "init", "--keyfile", keyfile.toString())).isZero();
        assertThat(keyfile).exists();
        assertThat(err.toString()).contains("PERMANENTLY");

        // with keyfile: works
        assertThat(stash(PASS + "\n", "env", "list", "--keyfile", keyfile.toString())).isZero();

        // without keyfile: refused with the unlock exit code and a pointed message
        assertThat(stash(PASS + "\n", "env", "list")).isEqualTo(ExitCodes.UNLOCK_FAILED);
        assertThat(err.toString()).contains("keyfile");

        // wrong keyfile: indistinguishable from wrong passphrase (by design)
        Path wrong = dir.resolve("wrong.key");
        Files.write(wrong, new byte[] {1, 2, 3});
        assertThat(stash(PASS + "\n", "env", "list", "--keyfile", wrong.toString()))
                .isEqualTo(ExitCodes.UNLOCK_FAILED);

        // status reports keyfile mode without needing the passphrase
        assertThat(stash("", "status", "--json")).isZero();
        assertThat(out.toString()).contains("\"keyfile\":true");
    }

    @Test
    void changePassphrasePreservesKeyfileMode() throws Exception {
        Files.createDirectories(keyfile.getParent());
        stash(PASS + "\n", "init", "--keyfile", keyfile.toString());

        assertThat(stash(PASS + "\nnew pass\n", "change-passphrase", "--keyfile", keyfile.toString())).isZero();
        assertThat(stash("new pass\n", "env", "list", "--keyfile", keyfile.toString())).isZero();
        assertThat(stash("new pass\n", "env", "list")).isEqualTo(ExitCodes.UNLOCK_FAILED);
    }

    @Test
    void missingKeyfilePathFailsClearly() {
        assertThat(stash(PASS + "\n", "init", "--keyfile", dir.resolve("nodir/k.key").toString()))
                .isEqualTo(ExitCodes.ERROR);
    }
}
