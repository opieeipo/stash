// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.gui.ui;

import java.util.Optional;
import javafx.animation.PauseTransition;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.util.Duration;

/** Small shared UI helpers. */
final class Ui {

    static final int CLIPBOARD_CLEAR_SECONDS = 20;

    private Ui() {}

    static void error(String header, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setHeaderText(header);
        alert.setContentText(message);
        alert.showAndWait();
    }

    static boolean confirm(String header, String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.OK, ButtonType.CANCEL);
        alert.setHeaderText(header);
        return alert.showAndWait().filter(b -> b == ButtonType.OK).isPresent();
    }

    /** Shows a secret in a selectable, monospaced read-only area. */
    static void reveal(String title, String secret) {
        TextArea area = new TextArea(secret);
        area.setEditable(false);
        area.setWrapText(true);
        area.setPrefRowCount(3);
        area.setStyle("-fx-font-family: monospace;");
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle(title);
        dialog.setHeaderText(title);
        dialog.getDialogPane().setContent(area);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.showAndWait();
    }

    /**
     * Copies to the system clipboard and clears it after {@value #CLIPBOARD_CLEAR_SECONDS}s,
     * unless the user has since copied something else.
     */
    static void copyWithAutoClear(String value, Label status, String what) {
        ClipboardContent content = new ClipboardContent();
        content.putString(value);
        Clipboard.getSystemClipboard().setContent(content);
        status.setText("Copied " + what + " — clipboard clears in " + CLIPBOARD_CLEAR_SECONDS + "s");
        PauseTransition clear = new PauseTransition(Duration.seconds(CLIPBOARD_CLEAR_SECONDS));
        clear.setOnFinished(e -> {
            Clipboard clipboard = Clipboard.getSystemClipboard();
            if (value.equals(clipboard.getString())) {
                clipboard.setContent(new ClipboardContent());
                status.setText("Clipboard cleared");
            }
        });
        clear.play();
    }

    static Optional<String> nonBlank(Optional<String> input) {
        return input.map(String::trim).filter(s -> !s.isEmpty());
    }
}
