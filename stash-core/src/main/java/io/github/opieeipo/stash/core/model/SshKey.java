// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.model;

import java.util.Arrays;
import java.util.Objects;

/**
 * An SSH keypair. The private key is stored in OpenSSH PEM form as raw bytes. Key generation and
 * ssh-agent integration arrive in Phase 2; the model exists now so the payload schema is stable.
 */
public record SshKey(String key, KeyAlgo algo, String publicKeyOpenssh, byte[] privateKeyOpenssh, String comment)
        implements Entry {

    public SshKey {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("ssh key id must not be blank");
        }
        publicKeyOpenssh = publicKeyOpenssh == null ? "" : publicKeyOpenssh;
        privateKeyOpenssh = privateKeyOpenssh == null ? new byte[0] : privateKeyOpenssh;
        comment = comment == null ? "" : comment;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof SshKey other
                && key.equals(other.key)
                && algo == other.algo
                && publicKeyOpenssh.equals(other.publicKeyOpenssh)
                && Arrays.equals(privateKeyOpenssh, other.privateKeyOpenssh)
                && comment.equals(other.comment);
    }

    @Override
    public int hashCode() {
        return Objects.hash(key, algo, publicKeyOpenssh, Arrays.hashCode(privateKeyOpenssh), comment);
    }

    @Override
    public String toString() {
        return "SshKey[key=%s, algo=%s, comment=%s]".formatted(key, algo, comment);
    }
}
