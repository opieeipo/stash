// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.gui.ui;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.opieeipo.stash.gui.GuiAsync;
import io.github.opieeipo.stash.gui.cli.Session;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.PasswordField;
import javafx.scene.control.Separator;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.ToolBar;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;

/** Main window: environment sidebar, entry tabs, toolbar, status bar. */
public final class MainPane extends BorderPane {

    private final Session session;
    private final ListView<String> envList = new ListView<>();
    private final Label status = new Label("Ready");
    private final Label envHeader = new Label("No environment selected");

    private final VariablesTab variablesTab = new VariablesTab(this);
    private final CredentialsTab credentialsTab = new CredentialsTab(this);
    private final NotesTab notesTab = new NotesTab(this);
    private final FilesTab filesTab = new FilesTab(this);
    private final SshTab sshTab = new SshTab(this);

    public MainPane(Session session, Runnable onLock) {
        this.session = session;

        Button newEnv = new Button("New env");
        newEnv.setOnAction(e -> createEnvironment());
        Button renameEnv = new Button("Rename");
        renameEnv.setOnAction(e -> renameEnvironment());
        Button deleteEnv = new Button("Delete");
        deleteEnv.setOnAction(e -> deleteEnvironment());
        Button generator = new Button("Generator");
        generator.setOnAction(e -> new GeneratorDialog(this).show());
        Button changePass = new Button("Change passphrase");
        changePass.setOnAction(e -> changePassphrase());
        Button backup = new Button("Backup…");
        backup.setOnAction(e -> backup());
        Button refresh = new Button("Refresh");
        refresh.setOnAction(e -> refreshEnvList(selectedEnv()));
        Button lock = new Button("Lock");
        lock.setOnAction(e -> onLock.run());

        setTop(new ToolBar(newEnv, renameEnv, deleteEnv, new Separator(),
                generator, changePass, backup, new Separator(), refresh, lock));

        envList.getSelectionModel().selectedItemProperty().addListener((obs, old, name) -> refreshSelected());
        envList.setPrefWidth(220);
        setLeft(envList);

        TabPane tabs = new TabPane(
                tab("Variables", variablesTab),
                tab("Credentials", credentialsTab),
                tab("Notes", notesTab),
                tab("Files", filesTab),
                tab("SSH keys", sshTab));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        envHeader.setStyle("-fx-font-size: 16px; -fx-font-weight: bold;");
        VBox center = new VBox(8, envHeader, tabs);
        center.setPadding(new Insets(10));
        javafx.scene.layout.VBox.setVgrow(tabs, javafx.scene.layout.Priority.ALWAYS);
        setCenter(center);

        status.setPadding(new Insets(4, 10, 4, 10));
        setBottom(status);
    }

    private static Tab tab(String title, javafx.scene.Node content) {
        return new Tab(title, content);
    }

    // ---- plumbing shared with the tabs ------------------------------------------------------

    Session session() {
        return session;
    }

    Window window() {
        return getScene().getWindow();
    }

    void setStatus(String message) {
        status.setText(message);
    }

    Label statusLabel() {
        return status;
    }

    String selectedEnv() {
        return envList.getSelectionModel().getSelectedItem();
    }

    /** Runs CLI work off the FX thread; errors land in an alert + status bar. */
    <T> void async(Supplier<T> work, Consumer<T> onSuccess) {
        GuiAsync.run(work, onSuccess, err -> {
            setStatus(err.getMessage());
            Ui.error("Command failed", err.getMessage());
        });
    }

    public void initialLoad() {
        refreshEnvList(null);
    }

    void refreshEnvList(String reselect) {
        async(() -> session.call(List.of("env", "list")), envs -> {
            List<String> names = new ArrayList<>();
            envs.forEach(e -> names.add(e.get("name").asText()));
            envList.getItems().setAll(names);
            if (reselect != null && names.contains(reselect)) {
                envList.getSelectionModel().select(reselect);
            } else if (!names.isEmpty()) {
                envList.getSelectionModel().selectFirst();
            } else {
                refreshSelected();
            }
            setStatus(names.size() + " environment(s)");
        });
    }

    void refreshSelected() {
        String name = selectedEnv();
        if (name == null) {
            envHeader.setText("No environment selected — create one with “New env”");
            JsonNode empty = null;
            variablesTab.update(null, empty);
            credentialsTab.update(null, empty);
            notesTab.update(null, empty);
            filesTab.update(null, empty);
            sshTab.update(null, empty);
            return;
        }
        async(() -> session.call(List.of("env", "show", name)), show -> {
            String desc = show.path("description").asText("");
            envHeader.setText(name + (desc.isEmpty() ? "" : " — " + desc));
            variablesTab.update(name, show);
            credentialsTab.update(name, show);
            notesTab.update(name, show);
            filesTab.update(name, show);
            sshTab.update(name, show);
        });
    }

    // ---- toolbar actions ---------------------------------------------------------------------

    private void createEnvironment() {
        TextInputDialog dialog = new TextInputDialog();
        dialog.setHeaderText("New environment");
        dialog.setContentText("Name:");
        Ui.nonBlank(dialog.showAndWait()).ifPresent(name ->
                async(() -> session.call(List.of("env", "create", name)), ok -> refreshEnvList(name)));
    }

    private void renameEnvironment() {
        String current = selectedEnv();
        if (current == null) {
            return;
        }
        TextInputDialog dialog = new TextInputDialog(current);
        dialog.setHeaderText("Rename '" + current + "'");
        dialog.setContentText("New name:");
        Ui.nonBlank(dialog.showAndWait()).ifPresent(next ->
                async(() -> session.call(List.of("env", "rename", current, next)), ok -> refreshEnvList(next)));
    }

    private void deleteEnvironment() {
        String current = selectedEnv();
        if (current == null) {
            return;
        }
        if (Ui.confirm("Delete environment", "Delete '" + current + "' and everything in it?")) {
            async(() -> session.call(List.of("env", "rm", current, "--force")), ok -> refreshEnvList(null));
        }
    }

    private void changePassphrase() {
        PasswordField next = new PasswordField();
        next.setPromptText("New passphrase");
        PasswordField confirm = new PasswordField();
        confirm.setPromptText("Confirm");
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Change master passphrase");
        dialog.setHeaderText("The vault is re-encrypted with a fresh key");
        dialog.getDialogPane().setContent(new VBox(8, next, confirm));
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        Optional<ButtonType> result = dialog.showAndWait();
        if (result.filter(b -> b == ButtonType.OK).isEmpty()) {
            return;
        }
        if (next.getText().isEmpty() || !next.getText().equals(confirm.getText())) {
            Ui.error("Change passphrase", "Passphrases are empty or do not match");
            return;
        }
        String newPass = next.getText();
        async(() -> session.call(List.of("change-passphrase"), newPass), ok -> {
            session.replacePassphrase(newPass.toCharArray());
            setStatus("Passphrase changed");
        });
    }

    private void backup() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Backup encrypted vault");
        chooser.setInitialFileName("vault.stash.backup");
        java.io.File dest = chooser.showSaveDialog(window());
        if (dest != null) {
            async(() -> session.callUnauthenticated(
                            List.of("backup", "--out", dest.getAbsolutePath())),
                    ok -> setStatus("Backed up (still encrypted) to " + dest));
        }
    }
}
