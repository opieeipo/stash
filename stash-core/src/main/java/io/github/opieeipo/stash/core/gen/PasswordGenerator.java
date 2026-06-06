// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.core.gen;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/**
 * Random password and diceware-style passphrase generation. All randomness comes from the caller's
 * {@link SecureRandom}; character/word selection uses rejection-free uniform sampling via
 * {@link SecureRandom#nextInt(int)}.
 *
 * <p>Passphrases use the EFF large wordlist (7776 words ≈ 12.9 bits of entropy per word).
 */
public final class PasswordGenerator {

    public static final String UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    public static final String LOWER = "abcdefghijklmnopqrstuvwxyz";
    public static final String DIGITS = "0123456789";
    public static final String SYMBOLS = "!@#$%^&*()-_=+[]{};:,.<>?";

    private static final String WORDLIST_RESOURCE = "/io/github/opieeipo/stash/core/gen/eff_large_wordlist.txt";
    private static List<String> words;

    private PasswordGenerator() {}

    /** Character-class options for {@link #generate}. */
    public record Options(int length, boolean upper, boolean lower, boolean digits, boolean symbols) {

        public Options {
            if (length < 1) {
                throw new IllegalArgumentException("length must be >= 1");
            }
            if (!upper && !lower && !digits && !symbols) {
                throw new IllegalArgumentException("at least one character class must be enabled");
            }
        }

        public static Options defaults() {
            return new Options(20, true, true, true, true);
        }
    }

    /**
     * Generates a password containing at least one character from every enabled class (when the
     * length allows), with the remainder drawn uniformly from the union alphabet.
     */
    public static char[] generate(Options options, SecureRandom random) {
        List<String> classes = new ArrayList<>();
        if (options.upper()) {
            classes.add(UPPER);
        }
        if (options.lower()) {
            classes.add(LOWER);
        }
        if (options.digits()) {
            classes.add(DIGITS);
        }
        if (options.symbols()) {
            classes.add(SYMBOLS);
        }
        String alphabet = String.join("", classes);

        char[] out = new char[options.length()];
        for (int i = 0; i < out.length; i++) {
            out[i] = alphabet.charAt(random.nextInt(alphabet.length()));
        }
        // Guarantee one char per enabled class at random positions (Fisher-Yates style placement).
        if (options.length() >= classes.size()) {
            int[] positions = distinctPositions(classes.size(), options.length(), random);
            for (int c = 0; c < classes.size(); c++) {
                String cls = classes.get(c);
                out[positions[c]] = cls.charAt(random.nextInt(cls.length()));
            }
        }
        return out;
    }

    /** Diceware-style passphrase from the EFF large wordlist. */
    public static String passphrase(int wordCount, String separator, SecureRandom random) {
        if (wordCount < 1) {
            throw new IllegalArgumentException("word count must be >= 1");
        }
        List<String> list = wordlist();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < wordCount; i++) {
            if (i > 0) {
                sb.append(separator);
            }
            sb.append(list.get(random.nextInt(list.size())));
        }
        return sb.toString();
    }

    static synchronized List<String> wordlist() {
        if (words == null) {
            try (InputStream in = PasswordGenerator.class.getResourceAsStream(WORDLIST_RESOURCE)) {
                if (in == null) {
                    throw new IllegalStateException("wordlist resource missing: " + WORDLIST_RESOURCE);
                }
                List<String> loaded = new ArrayList<>(7776);
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        // EFF format: "<dice>\t<word>"
                        int tab = line.indexOf('\t');
                        String word = (tab >= 0 ? line.substring(tab + 1) : line).trim();
                        if (!word.isEmpty()) {
                            loaded.add(word);
                        }
                    }
                }
                words = List.copyOf(loaded);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return words;
    }

    private static int[] distinctPositions(int count, int bound, SecureRandom random) {
        int[] all = new int[bound];
        for (int i = 0; i < bound; i++) {
            all[i] = i;
        }
        // Partial Fisher-Yates: shuffle the first `count` slots.
        for (int i = 0; i < count; i++) {
            int j = i + random.nextInt(bound - i);
            int tmp = all[i];
            all[i] = all[j];
            all[j] = tmp;
        }
        int[] picked = new int[count];
        System.arraycopy(all, 0, picked, 0, count);
        return picked;
    }
}
