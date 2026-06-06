// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.gui;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.application.Platform;

/**
 * Runs CLI calls off the FX thread, one at a time (each authenticated call pays an Argon2
 * unlock; serializing keeps memory use bounded), and marshals results back onto it.
 */
public final class GuiAsync {

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "stash-cli-worker");
        t.setDaemon(true);
        return t;
    });

    private GuiAsync() {}

    public static <T> void run(Supplier<T> work, Consumer<T> onSuccess, Consumer<Throwable> onError) {
        EXECUTOR.submit(() -> {
            try {
                T result = work.get();
                Platform.runLater(() -> onSuccess.accept(result));
            } catch (Throwable t) {
                Platform.runLater(() -> onError.accept(t));
            }
        });
    }
}
