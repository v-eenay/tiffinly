package com.progyan.tiffinly.ui.component;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.VBox;

/**
 * Picks one backup at startup, when the database cannot be read. Only files that
 * already passed the full check are shown, so the choice is always restorable.
 */
public final class RestoreChoice {

    private RestoreChoice() {
    }

    /** @return the chosen file, or empty when the operator cancels */
    public static Optional<Path> choose(List<Path> backups) {
        ListView<Path> list = new ListView<>(FXCollections.observableArrayList(backups));
        list.setPrefHeight(220);
        list.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(Path file, boolean empty) {
                super.updateItem(file, empty);
                setText(empty || file == null ? null : file.getFileName().toString());
            }
        });
        list.getSelectionModel().selectFirst();

        Label hint = new Label("The newest backup is first. Tiffinly keeps your damaged file.");
        hint.setWrapText(true);

        VBox content = new VBox(8, hint, list);
        content.setPadding(new Insets(4, 0, 0, 0));

        ButtonType restore = new ButtonType("Restore", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = Dialogs.cancel("Cancel");
        Dialog<Path> dialog = Dialogs.form(null, "Choose a backup", content, restore, cancel, null);
        dialog.setResultConverter(button ->
                button == restore ? list.getSelectionModel().getSelectedItem() : null);
        return dialog.showAndWait();
    }
}
