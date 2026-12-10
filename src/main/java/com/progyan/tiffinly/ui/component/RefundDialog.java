package com.progyan.tiffinly.ui.component;

import com.progyan.tiffinly.ui.i18n.Strings;
import java.util.Optional;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/**
 * Asked before a refund: the reason, which the ledger requires. The amount is the
 * saved order total; it is shown but never typed.
 */
public final class RefundDialog {

    private RefundDialog() {
    }

    /** Blocks until the operator confirms a reason or closes the dialog. */
    public static Optional<String> ask(Window owner, Strings strings, long amountPaisa) {
        Dialog<String> dialog = build(strings, amountPaisa);
        if (owner != null) {
            dialog.initOwner(owner);
        }
        // Put the cursor in the reason field, which the refund needs first.
        Platform.runLater(() -> {
            Node field = dialog.getDialogPane().lookup(".refund-reason");
            if (field != null) {
                field.requestFocus();
            }
        });
        return dialog.showAndWait();
    }

    /** The dialog without showing it, so a test can check its labels and buttons. */
    public static Dialog<String> build(Strings strings, long amountPaisa) {
        TextField reason = new TextField();
        reason.getStyleClass().addAll("text-field", "refund-reason");
        Label error = new Label(strings.text("orders.refund.reasonRequired"));
        error.getStyleClass().add("error-text");
        error.setVisible(false);
        error.setManaged(false);

        Label amount = new Label(strings.text("orders.refund.amount"));
        Label amountValue = new Label(strings.money(amountPaisa));
        amountValue.getStyleClass().addAll("mono", "refund-total");

        Label reasonLabel = new Label(strings.text("orders.refund.reason"));
        reasonLabel.setLabelFor(reason);
        reason.setAccessibleText(reasonLabel.getText());

        Label note = new Label(strings.text("orders.refund.note"));
        note.getStyleClass().add("hint");
        note.setWrapText(true);

        VBox form = new VBox(8,
                new Label(strings.text("orders.refund.header")),
                amount,
                amountValue,
                reasonLabel,
                reason,
                error,
                note);
        form.setPadding(new Insets(12));

        ButtonType refund = new ButtonType(
                strings.text("orders.refund"), ButtonBar.ButtonData.OK_DONE);
        Dialog<String> dialog = Dialogs.form(null, strings.text("orders.refund.title"), form,
                refund, Dialogs.cancel(strings.text("menu.cancel")), "action-danger");

        Node okButton = dialog.getDialogPane().lookupButton(refund);
        okButton.addEventFilter(ActionEvent.ACTION, event -> {
            if (reason.getText() == null || reason.getText().isBlank()) {
                error.setVisible(true);
                error.setManaged(true);
                event.consume();
            }
        });
        dialog.setResultConverter(chosen ->
                chosen == refund && reason.getText() != null ? reason.getText().trim() : null);

        return dialog;
    }
}
