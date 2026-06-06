// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.gui.ui;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Optional;
import javafx.scene.control.Button;
import javafx.scene.control.TextInputDialog;
import javafx.stage.FileChooser;

/** Encrypted config files: add from disk, save back out, delete. */
final class FilesTab extends EntryTab {

    FilesTab(MainPane main) {
        super(main, "files");
        table.getColumns().add(col("Id", "key"));
        table.getColumns().add(col("Filename", "filename"));
        table.getColumns().add(col("Bytes", "bytes"));
    }

    @Override
    protected Button[] buttons() {
        Button add = new Button("Add file…");
        add.setOnAction(e -> add());
        Button save = new Button("Save as…");
        save.setOnAction(e -> saveAs());
        Button delete = new Button("Delete");
        delete.setOnAction(e -> delete());
        return new Button[] {add, save, delete};
    }

    private void add() {
        if (!ready()) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Store file in vault");
        File source = chooser.showOpenDialog(main.window());
        if (source == null) {
            return;
        }
        TextInputDialog idDialog = new TextInputDialog(source.getName().replaceAll("\\W+", "-"));
        idDialog.setHeaderText("Store '" + source.getName() + "' in '" + envName + "'");
        idDialog.setContentText("Id:");
        Optional<String> id = Ui.nonBlank(idDialog.showAndWait());
        if (id.isEmpty()) {
            return;
        }
        main.async(() -> main.session().call(
                        List.of("file", "add", envName, id.get(), "--path", source.getAbsolutePath())),
                ok -> main.refreshSelected());
    }

    private void saveAs() {
        JsonNode row = selected();
        if (row == null || !ready()) {
            return;
        }
        String id = row.path("key").asText();
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save '" + id + "' from vault");
        chooser.setInitialFileName(row.path("filename").asText(id));
        File dest = chooser.showSaveDialog(main.window());
        if (dest == null) {
            return;
        }
        // The chooser already asked the user about overwriting; the CLI refuses existing files,
        // so honor the user's explicit confirmation here.
        try {
            Files.deleteIfExists(dest.toPath());
        } catch (IOException e) {
            Ui.error("Save file", "Cannot replace " + dest + ": " + e.getMessage());
            return;
        }
        main.async(() -> main.session().call(
                        List.of("file", "get", envName, id, "--out", dest.getAbsolutePath())),
                ok -> main.setStatus("Wrote " + dest + " (mode 600)"));
    }

    private void delete() {
        JsonNode row = selected();
        if (row == null || !ready()) {
            return;
        }
        String id = row.path("key").asText();
        main.async(() -> main.session().call(List.of("file", "rm", envName, id)), ok -> main.refreshSelected());
    }
}
