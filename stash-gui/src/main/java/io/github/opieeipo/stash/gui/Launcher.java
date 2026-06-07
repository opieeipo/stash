// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.gui;

/**
 * Plain-main entry point for classpath (non-modular) launches — jpackage app images and fat
 * jars. Launching a JavaFX {@code Application} subclass directly from the classpath fails with
 * "JavaFX runtime components are missing"; a non-Application main class sidesteps the check.
 */
public final class Launcher {

    private Launcher() {}

    public static void main(String[] args) {
        StashGuiApp.main(args);
    }
}
