// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.gen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import org.junit.jupiter.api.Test;

class PasswordGeneratorTest {

    private final SecureRandom random = new SecureRandom();

    @Test
    void honorsLength() {
        for (int len : new int[] {1, 8, 20, 64, 256}) {
            char[] pw = PasswordGenerator.generate(
                    new PasswordGenerator.Options(len, true, true, true, true), random);
            assertThat(pw).hasSize(len);
        }
    }

    @Test
    void containsOneOfEachEnabledClassWhenLengthAllows() {
        for (int i = 0; i < 50; i++) {
            String pw = new String(PasswordGenerator.generate(
                    new PasswordGenerator.Options(8, true, true, true, true), random));
            assertThat(pw).matches(".*[A-Z].*");
            assertThat(pw).matches(".*[a-z].*");
            assertThat(pw).matches(".*[0-9].*");
            assertThat(pw.chars().anyMatch(c -> PasswordGenerator.SYMBOLS.indexOf(c) >= 0)).isTrue();
        }
    }

    @Test
    void disabledClassesNeverAppear() {
        for (int i = 0; i < 50; i++) {
            String pw = new String(PasswordGenerator.generate(
                    new PasswordGenerator.Options(32, false, true, true, false), random));
            assertThat(pw).doesNotMatch(".*[A-Z].*");
            assertThat(pw.chars().noneMatch(c -> PasswordGenerator.SYMBOLS.indexOf(c) >= 0)).isTrue();
        }
    }

    @Test
    void allClassesDisabledIsRejected() {
        assertThatThrownBy(() -> new PasswordGenerator.Options(10, false, false, false, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void wordlistHasFullEffSize() {
        assertThat(PasswordGenerator.wordlist()).hasSize(7776).doesNotContain("");
    }

    @Test
    void passphraseJoinsRequestedWordCount() {
        String phrase = PasswordGenerator.passphrase(6, "-", random);
        assertThat(phrase.split("-")).hasSize(6);
        assertThat(phrase).doesNotContain(" ");
    }
}
