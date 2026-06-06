// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.gui.ui;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

/** Environment variables: list (secrets masked), add, reveal, copy, delete. */
final class VariablesTab extends EntryTab {

    VariablesTab(MainPane main) {
        super(main, "env");
        table.getColumns().add(col("Key", "key"));
        table.getColumns().add(col("Value", "value"));
        table.getColumns().add(col("Secret", "secret"));
    }

    @Override
    protected Button[] buttons() {
        Button add = new Button("Add / edit…");
        add.setOnAction(e -> add());
        Button reveal = new Button("Reveal");
        reveal.setOnAction(e -> withValue(value -> Ui.reveal(selected().path("key").asText(), value)));
        Button copy = new Button("Copy");
        copy.setOnAction(e -> withValue(value ->
                Ui.copyWithAutoClear(value, main.statusLabel(), selected().path("key").asText())));
        Button delete = new Button("Delete");
        delete.setOnAction(e -> delete());
        return new Button[] {add, reveal, copy, delete};
    }

    private void add() {
        if (!ready()) {
            return;
        }
        TextField key = new TextField();
        key.setPromptText("KEY");
        TextField value = new TextField();
        value.setPromptText("value");
        CheckBox secret = new CheckBox("Secret (masked in listings)");
        JsonNode current = selected();
        if (current != null) {
            key.setText(current.path("key").asText());
            secret.setSelected(current.path("secret").asBoolean());
        }
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Set variable");
        dialog.setHeaderText("Set a variable in '" + envName + "'");
        dialog.getDialogPane().setContent(new VBox(8, key, value, secret));
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        if (dialog.showAndWait().filter(b -> b == ButtonType.OK).isEmpty() || key.getText().isBlank()) {
            return;
        }
        String env = envName;
        List<String> args = secret.isSelected()
                ? List.of("set", env, key.getText().trim(), "--secret")
                : List.of("set", env, key.getText().trim());
        // value travels on stdin (bare-KEY form), never argv
        main.async(() -> main.session().call(args, value.getText()), ok -> main.refreshSelected());
    }

    private void withValue(java.util.function.Consumer<String> action) {
        JsonNode row = selected();
        if (row == null || !ready()) {
            return;
        }
        String key = row.path("key").asText();
        main.async(() -> main.session().call(List.of("get", envName, key, "--reveal")),
                json -> action.accept(json.path("value").asText()));
    }

    private void delete() {
        JsonNode row = selected();
        if (row == null || !ready()) {
            return;
        }
        String key = row.path("key").asText();
        main.async(() -> main.session().call(List.of("unset", envName, key)), ok -> main.refreshSelected());
    }
}
