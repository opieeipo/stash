// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.gui.ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

/** Secure notes. The env-show JSON lists only note ids; bodies load on demand. */
final class NotesTab extends EntryTab {

    NotesTab(MainPane main) {
        super(main, "notes");
        table.getColumns().add(col("Id", "key"));
    }

    @Override
    void update(String envName, JsonNode envShow) {
        this.envName = envName;
        table.getItems().clear();
        if (envShow != null && envShow.has("notes")) {
            // notes is an array of plain strings — wrap for the table's {key: ...} convention
            envShow.get("notes").forEach(id -> {
                ObjectNode row = JsonNodeFactory.instance.objectNode();
                row.put("key", id.asText());
                table.getItems().add(row);
            });
        }
    }

    @Override
    protected Button[] buttons() {
        Button add = new Button("Add / edit…");
        add.setOnAction(e -> add());
        Button view = new Button("View");
        view.setOnAction(e -> view());
        Button delete = new Button("Delete");
        delete.setOnAction(e -> delete());
        return new Button[] {add, view, delete};
    }

    private void add() {
        if (!ready()) {
            return;
        }
        TextField id = new TextField();
        id.setPromptText("id (e.g. runbook)");
        TextArea text = new TextArea();
        text.setPromptText("note text");
        text.setPrefRowCount(8);
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Add note");
        dialog.setHeaderText("Add a note to '" + envName + "'");
        dialog.getDialogPane().setContent(new VBox(8, id, text));
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        if (dialog.showAndWait().filter(b -> b == ButtonType.OK).isEmpty() || id.getText().isBlank()) {
            return;
        }
        // body travels on stdin, line by line
        String[] lines = text.getText().split("\\R", -1);
        main.async(() -> main.session().call(
                        List.of("note", "add", envName, id.getText().trim()), lines),
                ok -> main.refreshSelected());
    }

    private void view() {
        JsonNode row = selected();
        if (row == null || !ready()) {
            return;
        }
        String id = row.path("key").asText();
        main.async(() -> main.session().call(List.of("note", "get", envName, id)),
                json -> Ui.reveal(id, json.path("text").asText()));
    }

    private void delete() {
        JsonNode row = selected();
        if (row == null || !ready()) {
            return;
        }
        String id = row.path("key").asText();
        main.async(() -> main.session().call(List.of("note", "rm", envName, id)), ok -> main.refreshSelected());
    }
}
