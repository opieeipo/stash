// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.ssh;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.opieeipo.stash.core.model.KeyAlgo;
import io.github.opieeipo.stash.core.model.SshKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import org.bouncycastle.crypto.params.AsymmetricKeyParameter;
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters;
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters;
import org.bouncycastle.crypto.signers.Ed25519Signer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SshKeysTest {

    private final SecureRandom random = new SecureRandom();

    @Test
    void ed25519GenerateProducesOpenSshFormats() {
        SshKey key = SshKeys.generate("deploy", KeyAlgo.ED25519, "deploy@stash", random);

        assertThat(key.publicKeyOpenssh()).startsWith("ssh-ed25519 AAAA").endsWith(" deploy@stash");
        String pem = new String(key.privateKeyOpenssh(), StandardCharsets.US_ASCII);
        assertThat(pem)
                .startsWith("-----BEGIN OPENSSH PRIVATE KEY-----")
                .contains("-----END OPENSSH PRIVATE KEY-----");
    }

    @Test
    void rsaGenerateProducesOpenSshFormats() {
        SshKey key = SshKeys.generate("legacy", KeyAlgo.RSA_3072, "", random);

        assertThat(key.publicKeyOpenssh()).startsWith("ssh-rsa AAAA");
        assertThat(new String(key.privateKeyOpenssh(), StandardCharsets.US_ASCII))
                .startsWith("-----BEGIN RSA PRIVATE KEY-----");
    }

    @Test
    void generatedPrivateKeyReimportsToSamePublicKey() {
        SshKey original = SshKeys.generate("k", KeyAlgo.ED25519, "c", random);

        SshKey reimported = SshKeys.fromPrivateKeyPem("k", original.privateKeyOpenssh(), "c");
        assertThat(reimported.publicKeyOpenssh()).isEqualTo(original.publicKeyOpenssh());
        assertThat(reimported.algo()).isEqualTo(KeyAlgo.ED25519);
    }

    @Test
    void ed25519SignVerifyRoundTrip() {
        SshKey key = SshKeys.generate("k", KeyAlgo.ED25519, "", random);
        Ed25519PrivateKeyParameters priv =
                (Ed25519PrivateKeyParameters) SshKeys.parsePrivateKeyPem(key.privateKeyOpenssh());
        Ed25519PublicKeyParameters pub = priv.generatePublicKey();

        byte[] message = "the quick brown fox".getBytes(StandardCharsets.UTF_8);
        Ed25519Signer signer = new Ed25519Signer();
        signer.init(true, priv);
        signer.update(message, 0, message.length);
        byte[] signature = signer.generateSignature();

        Ed25519Signer verifier = new Ed25519Signer();
        verifier.init(false, pub);
        verifier.update(message, 0, message.length);
        assertThat(verifier.verifySignature(signature)).isTrue();
    }

    @Test
    void rejectsUndersizedRsaImport() {
        // ssh-keygen style 2048-bit keys are below our storage floor
        org.bouncycastle.crypto.generators.RSAKeyPairGenerator g =
                new org.bouncycastle.crypto.generators.RSAKeyPairGenerator();
        g.init(new org.bouncycastle.crypto.params.RSAKeyGenerationParameters(
                java.math.BigInteger.valueOf(65537), random, 2048, 100));
        AsymmetricKeyParameter priv = g.generateKeyPair().getPrivate();
        byte[] pem = SshKeys.privateKeyPem(priv);

        assertThatThrownBy(() -> SshKeys.fromPrivateKeyPem("k", pem, ""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("3072");
    }

    @Test
    void rejectsNonPemInput() {
        assertThatThrownBy(() -> SshKeys.fromPrivateKeyPem("k", "junk".getBytes(StandardCharsets.UTF_8), ""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("PEM");
    }

    /** Real-world interop: ssh-keygen must accept our private key and derive the same public key. */
    @Test
    void sshKeygenAcceptsGeneratedKey(@TempDir Path dir) throws Exception {
        assumeTrue(sshKeygenAvailable(), "ssh-keygen not on PATH");

        SshKey key = SshKeys.generate("interop", KeyAlgo.ED25519, "interop@test", random);
        Path priv = dir.resolve("id_test");
        Files.write(priv, key.privateKeyOpenssh());
        priv.toFile().setReadable(false, false);
        priv.toFile().setReadable(true, true);
        priv.toFile().setWritable(false, false);
        priv.toFile().setWritable(true, true);

        Process p = new ProcessBuilder("ssh-keygen", "-y", "-f", priv.toString())
                .redirectErrorStream(true)
                .start();
        String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        assertThat(p.waitFor()).as("ssh-keygen -y output: %s", output).isZero();

        // ssh-keygen prints "type base64 [comment]" — compare type+key, ignore comment differences
        String[] ours = key.publicKeyOpenssh().split(" ");
        String[] theirs = output.split(" ");
        assertThat(theirs[0]).isEqualTo(ours[0]);
        assertThat(theirs[1]).isEqualTo(ours[1]);
    }

    private static boolean sshKeygenAvailable() {
        try {
            return new ProcessBuilder("ssh-keygen", "-?").start().waitFor() <= 1;
        } catch (IOException | InterruptedException e) {
            return false;
        }
    }
}
