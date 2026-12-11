package com.progyan.tiffinly.ui.component;

import com.progyan.tiffinly.ui.i18n.Strings;
import java.util.Optional;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/**
 * The two order dialogs, shared by Orders and Kitchen.
 *
 * <p>Completing an unpaid order needs an explicit answer, because the service records
 * it in the audit log. Cancelling needs a nonblank reason, because the service rejects
 * an empty one. Both return the operator's answer; the caller performs the change.
 */
public final class OrderDialogs {

    private OrderDialogs() {
    }

    /** @return true only when the operator explicitly confirms the unpaid completion */
    public static boolean confirmUnpaid(Window owner, Strings strings) {
        ButtonType complete = new ButtonType(
                strings.text("orders.confirm.yes"), ButtonBar.ButtonData.OK_DONE);
        ButtonType keep = new ButtonType(
                strings.text("orders.confirm.no"), ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert alert = Dialogs.alert(Alert.AlertType.CONFIRMATION, owner,
                strings.text("orders.confirm.unpaidTitle"),
                strings.text("orders.confirm.unpaidHeader"));
        alert.getButtonTypes().setAll(complete, keep);
        Dialogs.styleButton(alert.getDialogPane(), complete, "action-primary");
        return alert.showAndWait().filter(chosen -> chosen == complete).isPresent();
    }

    /** @return a nonblank reason, or empty when the operator keeps the order */
    public static Optional<String> cancelReason(Window owner, Strings strings) {
        TextField reason = new TextField();
        reason.getStyleClass().addAll("text-field", "cancel-reason");
        Label error = new Label(strings.text("orders.cancel.reasonRequired"));
        error.getStyleClass().add("error-text");
        error.setVisible(false);
        error.setManaged(false);

        Label note = new Label(strings.text("orders.cancel.note"));
        note.getStyleClass().add("hint");
        note.setWrapText(true);

        Label reasonLabel = new Label(strings.text("orders.cancel.reason"));
        reasonLabel.setLabelFor(reason);
        reason.setAccessibleText(reasonLabel.getText());
        VBox form = new VBox(8,
                new Label(strings.text("orders.cancel.header")),
                reasonLabel,
                reason,
                error,
                note);
        form.setPadding(new Insets(12));

        ButtonType cancel = new ButtonType(
                strings.text("orders.cancel"), ButtonBar.ButtonData.OK_DONE);
        Dialog<String> dialog = Dialogs.form(owner, strings.text("orders.cancel.title"), form,
                cancel, Dialogs.cancel(strings.text("orders.keep")), "action-danger");

        Node okButton = dialog.getDialogPane().lookupButton(cancel);
        okButton.addEventFilter(ActionEvent.ACTION, event -> {
            if (reason.getText() == null || reason.getText().isBlank()) {
                error.setVisible(true);
                error.setManaged(true);
                event.consume();
            }
        });
        dialog.setResultConverter(chosen -> chosen == cancel ? reason.getText().trim() : null);

        Platform.runLater(reason::requestFocus);
        return dialog.showAndWait();
    }
}
