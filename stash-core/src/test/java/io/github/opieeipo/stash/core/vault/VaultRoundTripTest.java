// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.vault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.opieeipo.stash.core.model.ConnectionMeta;
import io.github.opieeipo.stash.core.model.Credential;
import io.github.opieeipo.stash.core.model.EnvVar;
import io.github.opieeipo.stash.core.model.Environment;
import io.github.opieeipo.stash.core.model.FileBlob;
import io.github.opieeipo.stash.core.model.Host;
import io.github.opieeipo.stash.core.model.KeyAlgo;
import io.github.opieeipo.stash.core.model.Note;
import io.github.opieeipo.stash.core.model.SshKey;
import io.github.opieeipo.stash.core.model.Vault;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class VaultRoundTripTest {

    // Small-but-real Argon2 params keep the suite fast.
    private static final char[] PASSPHRASE = "correct horse battery staple".toCharArray();

    @TempDir
    Path dir;

    private Path vaultPath() {
        return dir.resolve("test.stash");
    }

    private static Vault sampleVault() {
        Instant now = Instant.parse("2026-06-07T12:00:00Z");
        Environment env = new Environment(
                "staging",
                "Staging cluster — ünïcödé ✓",
                new ConnectionMeta(
                        List.of(new Host("staging.example.com", 22, "deploy")),
                        List.of("https://staging.example.com"),
                        Map.of("note", "VPN required")),
                List.of(
                        new EnvVar("DB_URL", "postgres://db:5432/app", false),
                        new EnvVar("DB_PASSWORD", "s3cr3t-π∆", true),
                        new Credential("registry", "robot", "hunter2", Map.of("url", "https://reg.example.com")),
                        new Note("runbook", "1. ssh in\n2. don't panic"),
                        new FileBlob("kubeconfig", "config", "text/yaml", "apiVersion: v1\n".getBytes(StandardCharsets.UTF_8)),
                        new SshKey("deploy-key", KeyAlgo.ED25519, "ssh-ed25519 AAAA test", new byte[] {1, 2, 3, 4}, "deploy@staging")));
        return Vault.empty(now).withEnvironment(env, now);
    }

    @Test
    void createWriteReadRoundTripPreservesEverything() throws Exception {
        VaultStore store = new VaultStore();
        Vault sample = sampleVault();

        try (UnlockedVault created = store.create(vaultPath(), PASSPHRASE.clone())) {
            store.save(vaultPath(), created.withVault(sample));
        }

        try (UnlockedVault reopened = new VaultStore().open(vaultPath(), PASSPHRASE.clone())) {
            assertThat(reopened.vault()).isEqualTo(sample);
        }
    }

    @Test
    void wrongPassphraseFailsWithoutPartialPlaintext() throws Exception {
        VaultStore store = new VaultStore();
        try (UnlockedVault created = store.create(vaultPath(), PASSPHRASE.clone())) {
            store.save(vaultPath(), created.withVault(sampleVault()));
        }

        assertThatThrownBy(() -> store.open(vaultPath(), "wrong passphrase".toCharArray()))
                .isInstanceOf(UnlockFailedException.class);
    }

    @Test
    void tamperedCiphertextIsRejected() throws Exception {
        VaultStore store = new VaultStore();
        try (UnlockedVault created = store.create(vaultPath(), PASSPHRASE.clone())) {
            store.save(vaultPath(), created.withVault(sampleVault()));
        }

        byte[] bytes = Files.readAllBytes(vaultPath());
        bytes[bytes.length - 1] ^= 0x01; // flip a bit inside ciphertext/tag
        Files.write(vaultPath(), bytes);

        assertThatThrownBy(() -> store.open(vaultPath(), PASSPHRASE.clone()))
                .isInstanceOf(UnlockFailedException.class);
    }

    @Test
    void tamperedHeaderIsRejected_aadBindsKdfParams() throws Exception {
        VaultStore store = new VaultStore();
        try (UnlockedVault created = store.create(vaultPath(), PASSPHRASE.clone())) {
            store.save(vaultPath(), created.withVault(sampleVault()));
        }

        byte[] bytes = Files.readAllBytes(vaultPath());
        // Offset 15..18 = ARGON2_ITERATIONS. Lowering it is a KDF downgrade attack; the
        // header-as-AAD design must make decryption fail.
        bytes[18] = 1;
        Files.write(vaultPath(), bytes);

        assertThatThrownBy(() -> store.open(vaultPath(), PASSPHRASE.clone()))
                .isInstanceOf(UnlockFailedException.class);
    }

    @Test
    void notAVaultFileGivesClearError(@TempDir Path other) throws Exception {
        Path bogus = other.resolve("bogus.stash");
        Files.writeString(bogus, "definitely not a vault, just some text long enough to pass length checks........");

        assertThatThrownBy(() -> new VaultStore().open(bogus, PASSPHRASE.clone()))
                .isInstanceOf(VaultFormatException.class)
                .hasMessageContaining("magic");
    }

    @Test
    void missingVaultThrowsNotFound() {
        assertThatThrownBy(() -> new VaultStore().open(vaultPath(), PASSPHRASE.clone()))
                .isInstanceOf(VaultNotFoundException.class);
    }

    @Test
    void saveCreatesBackupOfPreviousVersion() throws Exception {
        VaultStore store = new VaultStore();
        try (UnlockedVault created = store.create(vaultPath(), PASSPHRASE.clone())) {
            byte[] firstBytes = Files.readAllBytes(vaultPath());

            store.save(vaultPath(), created.withVault(sampleVault()));

            Path bak = dir.resolve("test.stash" + VaultStore.BACKUP_SUFFIX);
            assertThat(bak).exists();
            assertThat(Files.readAllBytes(bak)).isEqualTo(firstBytes);
            assertThat(dir.resolve("test.stash.tmp")).doesNotExist();
        }
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void vaultFileHasOwnerOnlyPermissions() throws Exception {
        try (UnlockedVault ignored = new VaultStore().create(vaultPath(), PASSPHRASE.clone())) {
            assertThat(java.nio.file.attribute.PosixFilePermissions.toString(
                            Files.getPosixFilePermissions(vaultPath())))
                    .isEqualTo("rw-------");
        }
    }

    @Test
    void changePassphraseRotatesSaltAndOldPassphraseStopsWorking() throws Exception {
        VaultStore store = new VaultStore();
        byte[] oldSalt;
        try (UnlockedVault created = store.create(vaultPath(), PASSPHRASE.clone())) {
            UnlockedVault withData = created.withVault(sampleVault());
            store.save(vaultPath(), withData);
            oldSalt = withData.kdfParams().salt().clone();
            store.changePassphrase(vaultPath(), withData, "new passphrase".toCharArray(), null).close();
        }

        assertThatThrownBy(() -> store.open(vaultPath(), PASSPHRASE.clone()))
                .isInstanceOf(UnlockFailedException.class);

        try (UnlockedVault reopened = store.open(vaultPath(), "new passphrase".toCharArray())) {
            assertThat(reopened.vault()).isEqualTo(sampleVault());
            assertThat(reopened.kdfParams().salt()).isNotEqualTo(oldSalt);
        }
    }

    @Test
    void vaultFileContainsNoPlaintextSecrets() throws Exception {
        VaultStore store = new VaultStore();
        try (UnlockedVault created = store.create(vaultPath(), PASSPHRASE.clone())) {
            store.save(vaultPath(), created.withVault(sampleVault()));
        }
        String raw = new String(Files.readAllBytes(vaultPath()), StandardCharsets.ISO_8859_1);
        assertThat(raw).doesNotContain("hunter2", "DB_PASSWORD", "postgres://", "staging");
    }
}
