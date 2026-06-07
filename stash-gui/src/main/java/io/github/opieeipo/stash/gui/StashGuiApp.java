// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.gui;

import io.github.opieeipo.stash.gui.cli.Session;
import io.github.opieeipo.stash.gui.cli.StashCliClient;
import io.github.opieeipo.stash.gui.ui.MainPane;
import io.github.opieeipo.stash.gui.ui.UnlockPane;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

/**
 * Stash desktop app. By design this is a thin facade: every vault operation shells out to the
 * stash CLI (see {@link StashCliClient}); the GUI contains no cryptography and never touches the
 * vault file directly.
 */
public final class StashGuiApp extends Application {

    private Stage stage;

    @Override
    public void start(Stage primaryStage) {
        this.stage = primaryStage;
        stage.setTitle("Stash");
        var icon = getClass().getResourceAsStream("icon.png");
        if (icon != null) {
            stage.getIcons().add(new javafx.scene.image.Image(icon));
        }
        showUnlock();
        stage.show();
    }

    private void showUnlock() {
        StashCliClient client;
        try {
            client = StashCliClient.resolve();
        } catch (IllegalStateException e) {
            stage.setScene(new Scene(UnlockPane.fatal(e.getMessage()), 560, 360));
            return;
        }
        UnlockPane unlock = new UnlockPane(client, this::showMain);
        stage.setScene(new Scene(unlock, 560, 360));
    }

    private void showMain(Session session) {
        MainPane main = new MainPane(session, () -> {
            session.lock();
            showUnlock();
        });
        stage.setScene(new Scene(main, 980, 640));
        main.initialLoad();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
