// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli;

/** A user-facing CLI error carrying its exit code. */
public final class CliException extends RuntimeException {

    private final int exitCode;

    public CliException(String message) {
        this(message, ExitCodes.ERROR);
    }

    public CliException(String message, int exitCode) {
        super(message);
        this.exitCode = exitCode;
    }

    public int exitCode() {
        return exitCode;
    }
}
