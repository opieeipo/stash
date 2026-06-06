// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.gui.ui;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** Credentials: id + username shown; password only on reveal/copy. */
final class CredentialsTab extends EntryTab {

    CredentialsTab(MainPane main) {
        super(main, "credentials");
        table.getColumns().add(col("Id", "key"));
        table.getColumns().add(col("Username", "username"));
    }

    @Override
    protected Button[] buttons() {
        Button add = new Button("Add…");
        add.setOnAction(e -> add());
        Button reveal = new Button("Reveal password");
        reveal.setOnAction(e -> withPassword(pw -> Ui.reveal(selected().path("key").asText(), pw)));
        Button copy = new Button("Copy password");
        copy.setOnAction(e -> withPassword(pw ->
                Ui.copyWithAutoClear(pw, main.statusLabel(), "password for '" + selected().path("key").asText() + "'")));
        Button delete = new Button("Delete");
        delete.setOnAction(e -> delete());
        return new Button[] {add, reveal, copy, delete};
    }

    private void add() {
        if (!ready()) {
            return;
        }
        TextField id = new TextField();
        id.setPromptText("id (e.g. registry)");
        TextField user = new TextField();
        user.setPromptText("username");
        PasswordField password = new PasswordField();
        password.setPromptText("password");
        Button generate = new Button("Generate");
        generate.setOnAction(e -> main.async(
                () -> main.session().callUnauthenticated(List.of("gen", "--length", "24")),
                json -> password.setText(json.get("generated").get(0).asText())));
        HBox passwordRow = new HBox(6, password, generate);
        HBox.setHgrow(password, Priority.ALWAYS);

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Add credential");
        dialog.setHeaderText("Add a credential to '" + envName + "'");
        dialog.getDialogPane().setContent(new VBox(8, id, user, passwordRow));
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        if (dialog.showAndWait().filter(b -> b == ButtonType.OK).isEmpty() || id.getText().isBlank()) {
            return;
        }
        // password travels on stdin (--password-stdin), never argv
        main.async(() -> main.session().call(
                        List.of("cred", "add", envName, id.getText().trim(),
                                "--user", user.getText().trim(), "--password-stdin"),
                        password.getText()),
                ok -> main.refreshSelected());
    }

    private void withPassword(java.util.function.Consumer<String> action) {
        JsonNode row = selected();
        if (row == null || !ready()) {
            return;
        }
        String id = row.path("key").asText();
        main.async(() -> main.session().call(
                        List.of("cred", "get", envName, id, "--reveal", "--field", "password")),
                json -> action.accept(json.path("value").asText()));
    }

    private void delete() {
        JsonNode row = selected();
        if (row == null || !ready()) {
            return;
        }
        String id = row.path("key").asText();
        main.async(() -> main.session().call(List.of("cred", "rm", envName, id)), ok -> main.refreshSelected());
    }
}
