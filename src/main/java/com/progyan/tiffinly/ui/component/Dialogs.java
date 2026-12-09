package com.progyan.tiffinly.ui.component;

import java.net.URL;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.stage.Window;

/**
 * The one place dialogs are built.
 *
 * <p>Every dialog and alert gets the app stylesheet and the owning window, so it
 * uses the same type, colour, radius and focus ring as the screen behind it. A
 * dialog that is created directly would fall back to the platform look.
 */
public final class Dialogs {

    /** Set by the shell, so a dialog in Nepali gets the Devanagari face too. */
    private static boolean nepali;

    private Dialogs() {
    }

    /** Follow the shell's language: Nepali text uses the bundled Devanagari face. */
    public static void setNepali(boolean value) {
        nepali = value;
    }

    /** A form dialog with a styled OK button and a Cancel button. */
    public static <T> Dialog<T> form(Window owner, String title, Node content,
                                     ButtonType ok, ButtonType cancel, String okStyleClass) {
        Dialog<T> dialog = new Dialog<>();
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.setTitle(title);
        DialogPane pane = dialog.getDialogPane();
        pane.setContent(content);
        pane.setMinWidth(380);
        style(pane);
        pane.getButtonTypes().addAll(ok, cancel);
        styleButton(pane, ok, okStyleClass);
        styleButton(pane, cancel, null);
        return dialog;
    }

    /** An alert with the app stylesheet and, when given, an owning window. */
    public static Alert alert(Alert.AlertType type, Window owner, String title, String header) {
        Alert alert = new Alert(type);
        if (owner != null) {
            alert.initOwner(owner);
        }
        alert.setTitle(title);
        alert.setHeaderText(header);
        style(alert.getDialogPane());
        return alert;
    }

    /** A Cancel button type with the shared label. */
    public static ButtonType cancel(String label) {
        return new ButtonType(label, ButtonBar.ButtonData.CANCEL_CLOSE);
    }

    public static void style(DialogPane pane) {
        URL stylesheet = Dialogs.class.getResource("/ui/app.css");
        if (stylesheet != null) {
            String url = stylesheet.toExternalForm();
            if (!pane.getStylesheets().contains(url)) {
                pane.getStylesheets().add(url);
            }
        }
        // A dialog is its own scene, so it does not inherit the shell's class. Set
        // the family on the pane itself; every child inherits it.
        pane.setStyle(nepali ? "-fx-font-family: 'IBM Plex Sans Devanagari';" : "");
    }

    /** Give a dialog button an action style; a null style leaves the base style. */
    public static void styleButton(DialogPane pane, ButtonType type, String styleClass) {
        Node button = pane.lookupButton(type);
        if (button == null) {
            return;
        }
        button.getStyleClass().add("button");
        if (styleClass != null) {
            button.getStyleClass().add(styleClass);
        }
    }
}
