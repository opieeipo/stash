// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.gui.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Drives the REAL stash CLI fat jar (wired via the {@code stash.cli.jar} system property by the
 * Gradle build) exactly the way the GUI does: subprocess, --json, passphrase + secret values on
 * stdin. This is the GUI's entire integration surface, tested headless.
 */
class StashCliClientTest {

    private static final String PASS = "gui test passphrase";

    @TempDir
    Path dir;

    private Session session;

    @BeforeEach
    void setUp() {
        StashCliClient client = StashCliClient.resolve();
        Path vault = dir.resolve("vault.stash");
        // init reads the new passphrase from stdin line 1
        client.runJson(vault, true, List.of("init"), List.of(PASS));
        session = new Session(client, vault, PASS.toCharArray());
    }

    @Test
    void fullGuiWorkflowAgainstRealCli() {
        session.call(List.of("env", "create", "staging", "--desc", "from gui"));

        // secret value via stdin (bare KEY) — never argv
        session.call(List.of("set", "staging", "DB_PASSWORD", "--secret"), "hunter2");

        JsonNode envs = session.call(List.of("env", "list"));
        assertThat(envs.get(0).get("name").asText()).isEqualTo("staging");
        assertThat(envs.get(0).get("entries").asInt()).isEqualTo(1);

        // bulk view masks the secret
        JsonNode show = session.call(List.of("env", "show", "staging"));
        assertThat(show.get("env").get(0).get("value").asText()).isEqualTo("<secret>");

        // on-demand reveal, value arrives via pipe
        JsonNode revealed = session.call(List.of("get", "staging", "DB_PASSWORD", "--reveal"));
        assertThat(revealed.get("value").asText()).isEqualTo("hunter2");

        // credential with password on stdin
        session.call(List.of("cred", "add", "staging", "registry", "--user", "robot", "--password-stdin"), "s3cret");
        JsonNode cred = session.call(List.of("cred", "get", "staging", "registry", "--reveal"));
        assertThat(cred.get("password").asText()).isEqualTo("s3cret");

        // generator needs no passphrase
        JsonNode gen = session.callUnauthenticated(List.of("gen", "--length", "24"));
        assertThat(gen.get("generated").get(0).asText()).hasSize(24);
    }

    @Test
    void wrongPassphraseSurfacesContractExitCode() {
        Session bad = new Session(session.client(), session.vault(), "wrong".toCharArray());
        assertThatThrownBy(() -> bad.call(List.of("env", "list")))
                .isInstanceOf(StashCliClient.CliCallException.class)
                .satisfies(e -> assertThat(((StashCliClient.CliCallException) e).exitCode())
                        .isEqualTo(StashCliClient.EXIT_UNLOCK_FAILED));
    }

    @Test
    void notFoundSurfacesContractExitCode() {
        assertThatThrownBy(() -> session.call(List.of("env", "show", "missing")))
                .isInstanceOf(StashCliClient.CliCallException.class)
                .satisfies(e -> assertThat(((StashCliClient.CliCallException) e).exitCode())
                        .isEqualTo(StashCliClient.EXIT_NOT_FOUND));
    }

    @Test
    void lockZeroesAndBlocks() {
        session.lock();
        assertThat(session.locked()).isTrue();
        assertThatThrownBy(() -> session.call(List.of("env", "list")))
                .isInstanceOf(IllegalStateException.class);
    }
}
