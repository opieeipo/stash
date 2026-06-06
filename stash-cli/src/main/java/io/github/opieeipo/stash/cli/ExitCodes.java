// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli;

/**
 * Stable exit-code contract. The GUI facade and shell scripts rely on these — never renumber.
 */
public final class ExitCodes {

    public static final int OK = 0;
    public static final int ERROR = 1;
    /** Usage errors are produced by picocli itself. */
    public static final int USAGE = 2;
    public static final int UNLOCK_FAILED = 3;
    public static final int VAULT_NOT_FOUND = 4;
    public static final int NOT_FOUND = 5;

    private ExitCodes() {}
}
