// SPDX-License-Identifier: Apache-2.0
package io.github.opieeipo.stash.gui.ui;

import com.fasterxml.jackson.databind.JsonNode;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;

/**
 * Base for the per-environment entry tabs: a table fed from one section of
 * {@code env show --json}, plus a button bar.
 */
abstract class EntryTab extends BorderPane {

    protected final MainPane main;
    protected final TableView<JsonNode> table = new TableView<>();
    protected String envName;

    EntryTab(MainPane main, String jsonArrayField) {
        this.main = main;
        this.jsonArrayField = jsonArrayField;
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        setCenter(table);
        HBox buttons = new HBox(8);
        buttons.setPadding(new Insets(8, 0, 0, 0));
        buttons.getChildren().addAll(buttons());
        setBottom(buttons);
        setPadding(new Insets(8));
    }

    private final String jsonArrayField;

    /** Buttons for the bottom bar; called once from the constructor. */
    protected abstract Button[] buttons();

    void update(String envName, JsonNode envShow) {
        this.envName = envName;
        table.getItems().clear();
        if (envShow != null && envShow.has(jsonArrayField)) {
            envShow.get(jsonArrayField).forEach(table.getItems()::add);
        }
    }

    protected JsonNode selected() {
        return table.getSelectionModel().getSelectedItem();
    }

    protected boolean ready() {
        return envName != null;
    }

    /** Column rendering one string field of the row's JSON object. */
    protected static TableColumn<JsonNode, String> col(String title, String field) {
        TableColumn<JsonNode, String> column = new TableColumn<>(title);
        column.setCellValueFactory(row -> new ReadOnlyStringWrapper(row.getValue().path(field).asText("")));
        return column;
    }
}
