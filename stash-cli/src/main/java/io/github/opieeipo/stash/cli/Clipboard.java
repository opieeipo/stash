// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.cli;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Clipboard access via the platform's native utility (no AWT — works headless and in native
 * images): pbcopy/pbpaste on macOS, wl-copy/xclip/xsel on Linux, PowerShell on Windows.
 *
 * <p>Reading the clipboard back lets auto-clear restore safely: we only clear if the clipboard
 * still holds the value we put there. Clipboard *managers* that keep history are outside our
 * control — see the threat model.
 */
final class Clipboard {

    private enum Platform {
        MAC,
        LINUX_WAYLAND,
        LINUX_X11_XCLIP,
        LINUX_X11_XSEL,
        WINDOWS,
        UNSUPPORTED
    }

    private Clipboard() {}

    static void copy(String text) throws IOException {
        Platform p = detect();
        List<String> cmd = switch (p) {
            case MAC -> List.of("pbcopy");
            case LINUX_WAYLAND -> List.of("wl-copy");
            case LINUX_X11_XCLIP -> List.of("xclip", "-selection", "clipboard");
            case LINUX_X11_XSEL -> List.of("xsel", "--clipboard", "--input");
            case WINDOWS -> List.of("powershell", "-NoProfile", "-Command",
                    "$input | Set-Clipboard");
            case UNSUPPORTED -> throw new CliException(
                    "no clipboard utility found (need pbcopy, wl-copy, xclip, or xsel)");
        };
        Process process = new ProcessBuilder(cmd).start();
        try (OutputStream stdin = process.getOutputStream()) {
            stdin.write(text.getBytes(StandardCharsets.UTF_8));
        }
        await(process, "clipboard copy");
    }

    /** Best-effort read-back; returns null when unavailable. */
    static String paste() {
        Platform p = detect();
        List<String> cmd = switch (p) {
            case MAC -> List.of("pbpaste");
            case LINUX_WAYLAND -> List.of("wl-paste", "--no-newline");
            case LINUX_X11_XCLIP -> List.of("xclip", "-selection", "clipboard", "-o");
            case LINUX_X11_XSEL -> List.of("xsel", "--clipboard", "--output");
            case WINDOWS -> List.of("powershell", "-NoProfile", "-Command", "Get-Clipboard -Raw");
            case UNSUPPORTED -> null;
        };
        if (cmd == null) {
            return null;
        }
        try {
            Process process = new ProcessBuilder(cmd).start();
            String content = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            await(process, "clipboard paste");
            return content;
        } catch (IOException | CliException e) {
            return null;
        }
    }

    /** Clears the clipboard only if it still contains {@code expected}. */
    static void clearIfUnchanged(String expected) throws IOException {
        String current = paste();
        if (current == null || current.strip().equals(expected.strip())) {
            copy("");
        }
    }

    private static void await(Process process, String what) {
        try {
            if (process.waitFor() != 0) {
                throw new CliException(what + " failed (exit " + process.exitValue() + ")");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CliException("interrupted during " + what);
        }
    }

    private static Platform detect() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("mac")) {
            return Platform.MAC;
        }
        if (os.contains("win")) {
            return Platform.WINDOWS;
        }
        if (System.getenv("WAYLAND_DISPLAY") != null && onPath("wl-copy")) {
            return Platform.LINUX_WAYLAND;
        }
        if (onPath("xclip")) {
            return Platform.LINUX_X11_XCLIP;
        }
        if (onPath("xsel")) {
            return Platform.LINUX_X11_XSEL;
        }
        return Platform.UNSUPPORTED;
    }

    private static boolean onPath(String tool) {
        String path = System.getenv("PATH");
        if (path == null) {
            return false;
        }
        for (String dir : path.split(java.io.File.pathSeparator)) {
            if (java.nio.file.Files.isExecutable(java.nio.file.Path.of(dir, tool))) {
                return true;
            }
        }
        return false;
    }
}
