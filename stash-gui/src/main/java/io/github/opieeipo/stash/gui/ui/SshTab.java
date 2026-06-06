// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.gui.ui;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

/** SSH keys: generate, copy public key, export private (600), load into ssh-agent. */
final class SshTab extends EntryTab {

    SshTab(MainPane main) {
        super(main, "sshKeys");
        table.getColumns().add(col("Id", "key"));
        table.getColumns().add(col("Algorithm", "algo"));
        table.getColumns().add(col("Comment", "comment"));
    }

    @Override
    protected Button[] buttons() {
        Button generate = new Button("Generate…");
        generate.setOnAction(e -> generate());
        Button copyPublic = new Button("Copy public key");
        copyPublic.setOnAction(e -> copyPublic());
        Button exportPrivate = new Button("Export private…");
        exportPrivate.setOnAction(e -> exportPrivate());
        Button load = new Button("Load into agent");
        load.setOnAction(e -> loadIntoAgent());
        Button delete = new Button("Delete");
        delete.setOnAction(e -> delete());
        return new Button[] {generate, copyPublic, exportPrivate, load, delete};
    }

    private void generate() {
        if (!ready()) {
            return;
        }
        TextField id = new TextField();
        id.setPromptText("id (e.g. deploy)");
        ChoiceBox<String> algo = new ChoiceBox<>();
        algo.getItems().addAll("ed25519", "rsa-3072", "rsa-4096");
        algo.setValue("ed25519");
        TextField comment = new TextField();
        comment.setPromptText("comment (optional)");
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Generate SSH key");
        dialog.setHeaderText("Generate a key into '" + envName + "'");
        dialog.getDialogPane().setContent(new VBox(8, id, algo, comment));
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        if (dialog.showAndWait().filter(b -> b == ButtonType.OK).isEmpty() || id.getText().isBlank()) {
            return;
        }
        List<String> args = comment.getText().isBlank()
                ? List.of("ssh", "gen", envName, id.getText().trim(), "--algo", algo.getValue())
                : List.of("ssh", "gen", envName, id.getText().trim(), "--algo", algo.getValue(),
                        "--comment", comment.getText().trim());
        main.async(() -> main.session().call(args), json -> {
            main.refreshSelected();
            Ui.reveal("Public key for '" + id.getText().trim() + "'", json.path("publicKey").asText());
        });
    }

    private void copyPublic() {
        JsonNode row = selected();
        if (row == null || !ready()) {
            return;
        }
        String id = row.path("key").asText();
        main.async(() -> main.session().call(List.of("ssh", "export", envName, id)),
                json -> Ui.copyWithAutoClear(json.path("publicKey").asText(), main.statusLabel(),
                        "public key '" + id + "'"));
    }

    private void exportPrivate() {
        JsonNode row = selected();
        if (row == null || !ready()) {
            return;
        }
        String id = row.path("key").asText();
        if (!Ui.confirm("Export private key",
                "The private key will be written to disk (mode 600). Prefer “Load into agent” "
                        + "when you just need to use the key. Continue?")) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export private key");
        chooser.setInitialFileName("id_" + id);
        File dest = chooser.showSaveDialog(main.window());
        if (dest == null) {
            return;
        }
        try {
            Files.deleteIfExists(dest.toPath()); // chooser already confirmed overwrite
        } catch (IOException e) {
            Ui.error("Export private key", "Cannot replace " + dest + ": " + e.getMessage());
            return;
        }
        main.async(() -> main.session().call(
                        List.of("ssh", "export", envName, id, "--private", "--out", dest.getAbsolutePath())),
                ok -> main.setStatus("Wrote private key to " + dest + " (mode 600)"));
    }

    private void loadIntoAgent() {
        JsonNode row = selected();
        if (row == null || !ready()) {
            return;
        }
        String id = row.path("key").asText();
        main.async(() -> main.session().call(
                        List.of("ssh", "load", envName, id, "--ttl", "3600")),
                ok -> main.setStatus("Loaded '" + id + "' into ssh-agent (expires in 1h)"));
    }

    private void delete() {
        JsonNode row = selected();
        if (row == null || !ready()) {
            return;
        }
        String id = row.path("key").asText();
        if (Ui.confirm("Delete SSH key", "Delete '" + id + "'? The private key cannot be recovered.")) {
            main.async(() -> main.session().call(List.of("ssh", "rm", envName, id)), ok -> main.refreshSelected());
        }
    }
}
