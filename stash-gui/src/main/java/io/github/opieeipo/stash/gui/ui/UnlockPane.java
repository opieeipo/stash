// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.gui.ui;

import io.github.opieeipo.stash.gui.GuiAsync;
import io.github.opieeipo.stash.gui.cli.Session;
import io.github.opieeipo.stash.gui.cli.StashCliClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

/** Open-or-create screen: vault path + master passphrase. */
public final class UnlockPane extends VBox {

    private final StashCliClient client;
    private final Consumer<Session> onUnlocked;

    private final TextField vaultField = new TextField(defaultVault().toString());
    private final TextField keyfileField = new TextField();
    private final PasswordField passphraseField = new PasswordField();
    private final PasswordField confirmField = new PasswordField();
    private final Label status = new Label();
    private final Button unlockButton = new Button("Unlock");
    private final Button createButton = new Button("Create new vault");

    public UnlockPane(StashCliClient client, Consumer<Session> onUnlocked) {
        this.client = client;
        this.onUnlocked = onUnlocked;

        setSpacing(12);
        setPadding(new Insets(28));
        setAlignment(Pos.CENTER_LEFT);

        Label title = new Label("Stash");
        title.setStyle("-fx-font-size: 24px; -fx-font-weight: bold;");
        Label byline = new Label("by Matthew Frazier");
        byline.setStyle("-fx-font-size: 12px; -fx-text-fill: -fx-mid-text-color;");
        VBox titleBox = new VBox(2, title, byline);
        titleBox.setAlignment(Pos.CENTER_LEFT);
        var logoStream = UnlockPane.class.getResourceAsStream("/io/github/opieeipo/stash/gui/icon.png");
        if (logoStream != null) {
            javafx.scene.image.ImageView logo =
                    new javafx.scene.image.ImageView(new javafx.scene.image.Image(logoStream));
            logo.setFitHeight(56);
            logo.setPreserveRatio(true);
            logo.setSmooth(true);
            HBox brand = new HBox(14, logo, titleBox);
            brand.setAlignment(Pos.CENTER_LEFT);
            getChildren().add(brand);
        } else {
            getChildren().add(titleBox);
        }

        Button browse = new Button("…");
        browse.setOnAction(e -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Choose vault file");
            java.io.File chosen = chooser.showOpenDialog(getScene().getWindow());
            if (chosen != null) {
                vaultField.setText(chosen.getAbsolutePath());
            }
        });
        HBox vaultRow = new HBox(6, vaultField, browse);
        HBox.setHgrow(vaultField, Priority.ALWAYS);

        keyfileField.setPromptText("Optional — required if the vault was created with one");
        Button browseKeyfile = new Button("…");
        browseKeyfile.setOnAction(e -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Choose keyfile");
            java.io.File chosen = chooser.showOpenDialog(getScene().getWindow());
            if (chosen != null) {
                keyfileField.setText(chosen.getAbsolutePath());
            }
        });
        HBox keyfileRow = new HBox(6, keyfileField, browseKeyfile);
        HBox.setHgrow(keyfileField, Priority.ALWAYS);

        passphraseField.setPromptText("Master passphrase");
        passphraseField.setOnAction(e -> unlock());
        confirmField.setPromptText("Confirm passphrase (when creating)");
        confirmField.setVisible(false);
        confirmField.setManaged(false);

        unlockButton.setDefaultButton(true);
        unlockButton.setOnAction(e -> unlock());
        createButton.setOnAction(e -> create());
        HBox buttons = new HBox(8, unlockButton, createButton);

        status.setWrapText(true);

        getChildren().addAll(new Label("Vault file"), vaultRow,
                new Label("Keyfile (second factor)"), keyfileRow,
                new Label("Passphrase"), passphraseField, confirmField, buttons, status);
    }

    /** Shown when the CLI binary itself cannot be located. */
    public static UnlockPane fatal(String message) {
        UnlockPane pane = new UnlockPane(null, s -> {});
        pane.unlockButton.setDisable(true);
        pane.createButton.setDisable(true);
        pane.status.setText(message);
        return pane;
    }

    private Path keyfileOrNull() {
        String text = keyfileField.getText().trim();
        return text.isEmpty() ? null : Path.of(text);
    }

    private void unlock() {
        Path vault = Path.of(vaultField.getText().trim());
        char[] passphrase = passphraseField.getText().toCharArray();
        if (passphrase.length == 0) {
            status.setText("Enter the passphrase");
            return;
        }
        busy(true, "Unlocking…");
        Session candidate = new Session(client, vault, passphrase, keyfileOrNull());
        GuiAsync.run(
                () -> candidate.call(List.of("env", "list")),
                ok -> {
                    passphraseField.clear();
                    onUnlocked.accept(candidate);
                },
                err -> {
                    busy(false, errorMessage(err));
                    candidate.lock();
                });
    }

    private void create() {
        if (!confirmField.isVisible()) {
            confirmField.setVisible(true);
            confirmField.setManaged(true);
            status.setText("Confirm the passphrase, then press Create again");
            return;
        }
        if (!passphraseField.getText().equals(confirmField.getText())) {
            status.setText("Passphrases do not match");
            return;
        }
        Path vault = Path.of(vaultField.getText().trim());
        if (Files.exists(vault)) {
            status.setText("A vault already exists there — use Unlock");
            return;
        }
        String passphrase = passphraseField.getText();
        if (passphrase.isEmpty()) {
            status.setText("Enter a passphrase");
            return;
        }
        Path keyfile = keyfileOrNull();
        if (keyfile != null && !Files.exists(keyfile)
                && !Ui.confirm("Generate keyfile",
                        "A new keyfile will be generated at:\n" + keyfile
                                + "\n\nThe vault will REQUIRE it on every unlock. If every copy of the"
                                + " keyfile is lost, the vault is permanently undecryptable."
                                + " Keep a backup copy somewhere separate.\n\nContinue?")) {
            return;
        }
        busy(true, "Creating vault…");
        List<String> initArgs = keyfile == null
                ? List.of("init")
                : List.of("init", "--keyfile", keyfile.toString());
        GuiAsync.run(
                () -> client.runJson(vault, true, initArgs, List.of(passphrase)),
                ok -> {
                    passphraseField.clear();
                    confirmField.clear();
                    onUnlocked.accept(new Session(client, vault, passphrase.toCharArray(), keyfile));
                },
                err -> busy(false, errorMessage(err)));
    }

    private void busy(boolean busy, String message) {
        unlockButton.setDisable(busy);
        createButton.setDisable(busy);
        status.setText(message);
    }

    private static String errorMessage(Throwable t) {
        if (t instanceof StashCliClient.CliCallException cli) {
            return switch (cli.exitCode()) {
                case StashCliClient.EXIT_UNLOCK_FAILED -> "Wrong passphrase (or the vault is corrupted)";
                case StashCliClient.EXIT_VAULT_NOT_FOUND -> "No vault at that path — create one?";
                default -> cli.getMessage();
            };
        }
        return t.getMessage();
    }

    private static Path defaultVault() {
        String env = System.getenv("STASH_VAULT");
        if (env != null && !env.isBlank()) {
            return Path.of(env);
        }
        return Path.of(System.getProperty("user.home"), ".stash", "vault.stash");
    }
}
