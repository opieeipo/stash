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
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

/** Phase 2 commands: ssh and file. */
class SshFileCommandsTest {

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
        stash(PASS + "\n", "init");
        stash(PASS + "\n", "env", "create", "staging");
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

    // ---- ssh -------------------------------------------------------------------------------

    @Test
    void sshGenListExportLifecycle() throws Exception {
        assertThat(stash(PASS + "\n", "ssh", "gen", "staging", "deploy", "--comment", "deploy@ci")).isZero();
        assertThat(out.toString()).contains("ssh-ed25519 AAAA").contains("deploy@ci");

        assertThat(stash(PASS + "\n", "ssh", "list", "staging")).isZero();
        assertThat(out.toString()).contains("deploy").contains("ED25519");

        // public key to stdout
        assertThat(stash(PASS + "\n", "ssh", "export", "staging", "deploy")).isZero();
        String publicLine = out.toString().trim();
        assertThat(publicLine).startsWith("ssh-ed25519 ");

        // private key requires --out, never stdout
        assertThat(stash(PASS + "\n", "ssh", "export", "staging", "deploy", "--private"))
                .isEqualTo(ExitCodes.ERROR);

        Path keyFile = dir.resolve("id_deploy");
        assertThat(stash(PASS + "\n", "ssh", "export", "staging", "deploy", "--private", "--out", keyFile.toString()))
                .isZero();
        assertThat(new String(Files.readAllBytes(keyFile), StandardCharsets.US_ASCII))
                .startsWith("-----BEGIN OPENSSH PRIVATE KEY-----");

        // duplicate id is refused
        assertThat(stash(PASS + "\n", "ssh", "gen", "staging", "deploy")).isEqualTo(ExitCodes.ERROR);

        // rm, then export → NOT_FOUND
        assertThat(stash(PASS + "\n", "ssh", "rm", "staging", "deploy")).isZero();
        assertThat(stash(PASS + "\n", "ssh", "export", "staging", "deploy")).isEqualTo(ExitCodes.NOT_FOUND);
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void sshExportPrivateWritesOwnerOnlyPerms() throws Exception {
        stash(PASS + "\n", "ssh", "gen", "staging", "k");
        Path keyFile = dir.resolve("id_k");
        assertThat(stash(PASS + "\n", "ssh", "export", "staging", "k", "--private", "--out", keyFile.toString()))
                .isZero();
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(keyFile)))
                .isEqualTo("rw-------");
    }

    @Test
    void sshAddImportsExistingKeyAndRoundTrips() throws Exception {
        // generate, export private, re-import under a new id — public keys must match
        stash(PASS + "\n", "ssh", "gen", "staging", "original");
        stash(PASS + "\n", "ssh", "export", "staging", "original");
        String originalPublic = out.toString().trim().replaceAll(" \\S*@stash$", "");

        Path keyFile = dir.resolve("id_orig");
        stash(PASS + "\n", "ssh", "export", "staging", "original", "--private", "--out", keyFile.toString());

        assertThat(stash(PASS + "\n", "ssh", "add", "staging", "imported", "--private", keyFile.toString())).isZero();
        assertThat(stash(PASS + "\n", "ssh", "export", "staging", "imported")).isZero();
        assertThat(out.toString().trim()).startsWith(originalPublic);
    }

    @Test
    void sshLoadFailsCleanlyWithoutAgent() {
        stash(PASS + "\n", "ssh", "gen", "staging", "k");
        // Ensure no agent: SSH_AUTH_SOCK can't be unset per-test portably, so only assert
        // the failure path when it is genuinely absent.
        if (System.getenv("SSH_AUTH_SOCK") == null
                && !System.getProperty("os.name", "").toLowerCase().contains("win")) {
            assertThat(stash(PASS + "\n", "ssh", "load", "staging", "k")).isEqualTo(ExitCodes.ERROR);
            assertThat(err.toString()).contains("SSH_AUTH_SOCK");
        }
    }

    @Test
    void sshGenJsonOutput() {
        assertThat(stash(PASS + "\n", "ssh", "gen", "staging", "k", "--json")).isZero();
        assertThat(out.toString())
                .contains("\"algo\":\"ED25519\"")
                .contains("\"generated\":true")
                .contains("ssh-ed25519 ");
    }

    // ---- file ------------------------------------------------------------------------------

    @Test
    void fileAddGetListRmLifecycle() throws Exception {
        byte[] binary = new byte[512];
        new java.util.Random(42).nextBytes(binary);
        Path source = dir.resolve("kubeconfig.bin");
        Files.write(source, binary);

        assertThat(stash(PASS + "\n", "file", "add", "staging", "kube", "--path", source.toString())).isZero();

        assertThat(stash(PASS + "\n", "file", "list", "staging")).isZero();
        assertThat(out.toString()).contains("kube").contains("kubeconfig.bin").contains("512");

        Path restored = dir.resolve("restored.bin");
        assertThat(stash(PASS + "\n", "file", "get", "staging", "kube", "--out", restored.toString())).isZero();
        assertThat(Files.readAllBytes(restored)).isEqualTo(binary);

        // refuses to overwrite
        assertThat(stash(PASS + "\n", "file", "get", "staging", "kube", "--out", restored.toString()))
                .isEqualTo(ExitCodes.ERROR);

        assertThat(stash(PASS + "\n", "file", "rm", "staging", "kube")).isZero();
        assertThat(stash(PASS + "\n", "file", "list", "staging", "--json")).isZero();
        assertThat(out.toString().trim()).isEqualTo("[]");
    }

    @Test
    void fileGetRequiresExactlyOneDestination() throws Exception {
        Path source = dir.resolve("f.txt");
        Files.writeString(source, "x");
        stash(PASS + "\n", "file", "add", "staging", "f", "--path", source.toString());

        assertThat(stash(PASS + "\n", "file", "get", "staging", "f")).isEqualTo(ExitCodes.ERROR);
        assertThat(stash(PASS + "\n", "file", "get", "staging", "f",
                "--out", dir.resolve("o").toString(), "--stdout")).isEqualTo(ExitCodes.ERROR);
    }

    @Test
    void fileAddMissingSourceExitsNotFound() {
        assertThat(stash(PASS + "\n", "file", "add", "staging", "x", "--path", dir.resolve("nope").toString()))
                .isEqualTo(ExitCodes.NOT_FOUND);
    }
}
