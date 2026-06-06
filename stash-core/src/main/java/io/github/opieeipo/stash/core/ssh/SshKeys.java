// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.ssh;

import io.github.opieeipo.stash.core.model.KeyAlgo;
import io.github.opieeipo.stash.core.model.SshKey;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import org.bouncycastle.crypto.AsymmetricCipherKeyPair;
import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator;
import org.bouncycastle.crypto.generators.RSAKeyPairGenerator;
import org.bouncycastle.crypto.params.AsymmetricKeyParameter;
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters;
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters;
import org.bouncycastle.crypto.params.RSAKeyGenerationParameters;
import org.bouncycastle.crypto.params.RSAKeyParameters;
import org.bouncycastle.crypto.params.RSAPrivateCrtKeyParameters;
import org.bouncycastle.crypto.util.OpenSSHPrivateKeyUtil;
import org.bouncycastle.crypto.util.OpenSSHPublicKeyUtil;
import org.bouncycastle.util.io.pem.PemObject;
import org.bouncycastle.util.io.pem.PemReader;
import org.bouncycastle.util.io.pem.PemWriter;

/**
 * SSH keypair generation and OpenSSH-format encoding via Bouncy Castle's lightweight API.
 *
 * <p>ed25519 private keys are written in the {@code openssh-key-v1} container
 * ({@code -----BEGIN OPENSSH PRIVATE KEY-----}); RSA private keys in PKCS#1
 * ({@code -----BEGIN RSA PRIVATE KEY-----}). Both are accepted by OpenSSH.
 */
public final class SshKeys {

    private static final BigInteger RSA_E = BigInteger.valueOf(65537);

    private SshKeys() {}

    /** Generates a fresh keypair and returns it as a vault entry. */
    public static SshKey generate(String id, KeyAlgo algo, String comment, SecureRandom random) {
        AsymmetricCipherKeyPair pair = switch (algo) {
            case ED25519 -> ed25519(random);
            case RSA_3072 -> rsa(3072, random);
            case RSA_4096 -> rsa(4096, random);
        };
        return new SshKey(
                id,
                algo,
                publicKeyLine(pair.getPublic(), comment),
                privateKeyPem(pair.getPrivate()),
                comment);
    }

    /** Imports an existing unencrypted private key PEM (openssh-key-v1 or PKCS#1). */
    public static SshKey fromPrivateKeyPem(String id, byte[] pemBytes, String comment) {
        AsymmetricKeyParameter priv = parsePrivateKeyPem(pemBytes);
        AsymmetricKeyParameter pub;
        KeyAlgo algo;
        if (priv instanceof Ed25519PrivateKeyParameters ed) {
            pub = ed.generatePublicKey();
            algo = KeyAlgo.ED25519;
        } else if (priv instanceof RSAPrivateCrtKeyParameters rsa) {
            pub = new RSAKeyParameters(false, rsa.getModulus(), rsa.getPublicExponent());
            int bits = rsa.getModulus().bitLength();
            if (bits < 3072) {
                throw new IllegalArgumentException(
                        "RSA key is only " + bits + " bits; Stash stores >= 3072-bit RSA or ed25519");
            }
            algo = bits >= 4096 ? KeyAlgo.RSA_4096 : KeyAlgo.RSA_3072;
        } else {
            throw new IllegalArgumentException(
                    "unsupported key type " + priv.getClass().getSimpleName() + " (ed25519 and RSA are supported)");
        }
        return new SshKey(id, algo, publicKeyLine(pub, comment), pemBytes, comment);
    }

    /** Parses an unencrypted private key PEM into BC parameters. */
    public static AsymmetricKeyParameter parsePrivateKeyPem(byte[] pemBytes) {
        try (PemReader reader = new PemReader(new StringReader(new String(pemBytes, StandardCharsets.US_ASCII)))) {
            PemObject pem = reader.readPemObject();
            if (pem == null) {
                throw new IllegalArgumentException("not a PEM file");
            }
            if (pem.getType().contains("ENCRYPTED")
                    || (pem.getType().equals("OPENSSH PRIVATE KEY") && looksPassphraseProtected(pem.getContent()))) {
                throw new IllegalArgumentException(
                        "private key is passphrase-protected; decrypt it first (ssh-keygen -p -N '')");
            }
            return OpenSSHPrivateKeyUtil.parsePrivateKeyBlob(pem.getContent());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String publicKeyLine(AsymmetricKeyParameter pub, String comment) {
        try {
            byte[] blob = OpenSSHPublicKeyUtil.encodePublicKey(pub);
            String type = pub instanceof RSAKeyParameters ? "ssh-rsa" : "ssh-ed25519";
            String base = type + " " + Base64.getEncoder().encodeToString(blob);
            return comment == null || comment.isBlank() ? base : base + " " + comment;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static byte[] privateKeyPem(AsymmetricKeyParameter priv) {
        try {
            byte[] blob = OpenSSHPrivateKeyUtil.encodePrivateKey(priv);
            String type = priv instanceof Ed25519PrivateKeyParameters ? "OPENSSH PRIVATE KEY" : "RSA PRIVATE KEY";
            StringWriter sw = new StringWriter();
            try (PemWriter writer = new PemWriter(sw)) {
                writer.writeObject(new PemObject(type, blob));
            }
            return sw.toString().getBytes(StandardCharsets.US_ASCII);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** openssh-key-v1 blobs start "openssh-key-v1\0" then ciphername; "none" means unprotected. */
    private static boolean looksPassphraseProtected(byte[] blob) {
        String head = new String(blob, 0, Math.min(blob.length, 64), StandardCharsets.ISO_8859_1);
        return head.startsWith("openssh-key-v1\0") && !head.contains("none");
    }

    private static AsymmetricCipherKeyPair ed25519(SecureRandom random) {
        Ed25519KeyPairGenerator generator = new Ed25519KeyPairGenerator();
        generator.init(new Ed25519KeyGenerationParameters(random));
        return generator.generateKeyPair();
    }

    private static AsymmetricCipherKeyPair rsa(int bits, SecureRandom random) {
        RSAKeyPairGenerator generator = new RSAKeyPairGenerator();
        generator.init(new RSAKeyGenerationParameters(RSA_E, random, bits, 100));
        return generator.generateKeyPair();
    }
}
