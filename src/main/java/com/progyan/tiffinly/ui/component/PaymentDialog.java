package com.progyan.tiffinly.ui.component;

import com.progyan.tiffinly.payments.PaymentMethod;
import com.progyan.tiffinly.ui.i18n.Strings;
import java.util.Optional;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/**
 * Asked when an unpaid order is paid at the counter: the method, and a reference
 * for a digital payment. The amount is shown but never typed; the service takes the
 * saved total.
 */
public final class PaymentDialog {

    /** What the operator chose: a method and an optional provider reference. */
    public record Entry(PaymentMethod method, String reference) {
    }

    private PaymentDialog() {
    }

    /** Blocks until the operator confirms or closes the dialog. */
    public static Optional<Entry> ask(Window owner, Strings strings, long amountPaisa,
                                      PaymentMethod defaultMethod) {
        Dialog<Entry> dialog = build(strings, amountPaisa, defaultMethod);
        if (owner != null) {
            dialog.initOwner(owner);
        }
        // Bring the cursor to the reference field for a digital payment.
        if (defaultMethod != PaymentMethod.CASH) {
            Platform.runLater(() -> {
                Node field = dialog.getDialogPane().lookup(".payment-reference");
                if (field != null) {
                    field.requestFocus();
                }
            });
        }
        return dialog.showAndWait();
    }

    /** The dialog without showing it, so a test can check its labels and buttons. */
    public static Dialog<Entry> build(Strings strings, long amountPaisa,
                                      PaymentMethod defaultMethod) {
        TextField reference = new TextField();
        reference.getStyleClass().addAll("text-field", "payment-reference");
        Label referenceLabel = new Label(strings.text("orders.pay.reference"));
        referenceLabel.setLabelFor(reference);
        reference.setAccessibleText(referenceLabel.getText());

        Label hint = new Label(strings.text("orders.pay.referenceHint"));
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);

        ToggleGroup methods = new ToggleGroup();
        VBox methodList = new VBox(4);
        methodList.getStyleClass().add("payment-methods");
        for (PaymentMethod method : PaymentMethod.values()) {
            RadioButton button = new RadioButton(strings.text(methodKey(method)));
            button.setUserData(method);
            button.setToggleGroup(methods);
            if (method == defaultMethod) {
                button.setSelected(true);
            }
            methodList.getChildren().add(button);
        }

        Label methodLabel = new Label(strings.text("orders.pay.method"));
        methodLabel.setLabelFor(methodList);
        methodList.setAccessibleText(methodLabel.getText());

        Label amount = new Label(strings.text("orders.pay.amount"));
        Label amountValue = new Label(strings.money(amountPaisa));
        amountValue.getStyleClass().addAll("mono", "payment-total");

        // A provider reference belongs to a digital payment only; cash has none.
        methods.selectedToggleProperty().addListener((observable, previous, selected) -> {
            boolean digital = selected != null
                    && selected.getUserData() != PaymentMethod.CASH;
            reference.setDisable(!digital);
            referenceLabel.setDisable(!digital);
            hint.setDisable(!digital);
        });
        boolean startsDigital = defaultMethod != PaymentMethod.CASH;
        reference.setDisable(!startsDigital);
        referenceLabel.setDisable(!startsDigital);
        hint.setDisable(!startsDigital);

        VBox form = new VBox(8,
                new Label(strings.text("orders.pay.header")),
                amount,
                amountValue,
                methodLabel,
                methodList,
                referenceLabel,
                reference,
                hint);
        form.setPadding(new Insets(12));

        ButtonType pay = new ButtonType(
                strings.text("orders.pay"), ButtonBar.ButtonData.OK_DONE);
        Dialog<Entry> dialog = Dialogs.form(null, strings.text("orders.pay.title"), form,
                pay, Dialogs.cancel(strings.text("menu.cancel")), "action-primary");
        dialog.setResultConverter(chosen -> {
            if (chosen != pay) {
                return null;
            }
            RadioButton selected = (RadioButton) methods.getSelectedToggle();
            PaymentMethod method = selected == null
                    ? PaymentMethod.CASH
                    : (PaymentMethod) selected.getUserData();
            String text = method == PaymentMethod.CASH ? null : reference.getText();
            return new Entry(method, text);
        });
        return dialog;
    }

    static String methodKey(PaymentMethod method) {
        return switch (method) {
            case CASH -> "pay.cash";
            case FONEPAY -> "pay.fonepay";
            case ESEWA -> "pay.esewa";
            case KHALTI -> "pay.khalti";
        };
    }
}
