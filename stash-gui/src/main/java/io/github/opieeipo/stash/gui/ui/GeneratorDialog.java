// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.gui.ui;

import java.util.ArrayList;
import java.util.List;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** Password / passphrase generator over `stash gen --json`. */
final class GeneratorDialog {

    private final MainPane main;
    private final Dialog<ButtonType> dialog = new Dialog<>();
    private final Spinner<Integer> length = new Spinner<>(4, 256, 20);
    private final CheckBox symbols = new CheckBox("Symbols");
    private final CheckBox digits = new CheckBox("Digits");
    private final CheckBox upper = new CheckBox("Uppercase");
    private final CheckBox passphraseMode = new CheckBox("Passphrase (EFF wordlist)");
    private final Spinner<Integer> words = new Spinner<>(3, 12, 6);
    private final TextField result = new TextField();

    GeneratorDialog(MainPane main) {
        this.main = main;
        symbols.setSelected(true);
        digits.setSelected(true);
        upper.setSelected(true);
        result.setEditable(false);
        result.setStyle("-fx-font-family: monospace;");

        Button generate = new Button("Generate");
        generate.setOnAction(e -> generate());
        Button copy = new Button("Copy");
        copy.setOnAction(e -> {
            if (!result.getText().isEmpty()) {
                Ui.copyWithAutoClear(result.getText(), main.statusLabel(), "generated value");
            }
        });
        HBox resultRow = new HBox(6, result, copy);
        HBox.setHgrow(result, Priority.ALWAYS);

        VBox content = new VBox(8,
                new HBox(8, new Label("Length"), length, upper, digits, symbols),
                new HBox(8, passphraseMode, new Label("Words"), words),
                generate, resultRow);
        dialog.setTitle("Generator");
        dialog.setHeaderText("Generate a password or passphrase");
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
    }

    void show() {
        dialog.show();
    }

    private void generate() {
        List<String> args = new ArrayList<>(List.of("gen"));
        if (passphraseMode.isSelected()) {
            args.addAll(List.of("--passphrase", "--words", String.valueOf(words.getValue())));
        } else {
            args.addAll(List.of("--length", String.valueOf(length.getValue())));
            if (!upper.isSelected()) {
                args.add("--no-upper");
            }
            if (!digits.isSelected()) {
                args.add("--no-digits");
            }
            if (!symbols.isSelected()) {
                args.add("--no-symbols");
            }
        }
        main.async(() -> main.session().callUnauthenticated(args),
                json -> result.setText(json.get("generated").get(0).asText()));
    }
}
