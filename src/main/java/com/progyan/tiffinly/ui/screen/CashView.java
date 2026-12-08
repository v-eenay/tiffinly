package com.progyan.tiffinly.ui.screen;

import com.progyan.tiffinly.cash.CashException;
import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.cash.CashSession;
import com.progyan.tiffinly.cash.ClosePreview;
import com.progyan.tiffinly.ui.format.Money;
import com.progyan.tiffinly.ui.i18n.Strings;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Cash: open the day's session with its float, close it against a counted drawer, and
 * see the difference.
 *
 * <p>Service calls run on a background thread. The close dialog shows the expected
 * cash plus the warnings the service returns (unfinished orders, a session that
 * outlived the business-day cutoff); the close itself recalculates inside its
 * transaction. No business rule lives here.
 */
public final class CashView extends BorderPane {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final Strings strings;
    private final CashService cash;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "cash-screen");
        thread.setDaemon(true);
        return thread;
    });

    private final VBox content = new VBox(12);
    private final TextField floatField = new TextField();
    private final Label floatError = new Label();

    private CashSession openSession;
    private CashSession closedSession;

    public CashView(Strings strings, CashService cash) {
        this.strings = strings;
        this.cash = cash;

        getStyleClass().add("cash");
        setTop(header());
        setCenter(content);
        strings.localeProperty().addListener((observable, previous, current) -> render());
        load();
    }

    private Node header() {
        Label title = new Label();
        title.textProperty().bind(strings.bind("nav.cash"));
        title.getStyleClass().add("view-title");

        HBox header = new HBox(10, title);
        header.getStyleClass().add("view-header");
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    // --- loading and rendering ------------------------------------------------

    private void load() {
        worker.submit(() -> {
            try {
                CashSession current = cash.currentSession().orElse(null);
                Platform.runLater(() -> {
                    openSession = current;
                    render();
                });
            } catch (RuntimeException failure) {
                report(failure, "cash.error.load");
            }
        });
    }

    private void render() {
        content.getChildren().clear();
        if (openSession != null) {
            content.getChildren().add(openPane(openSession));
            return;
        }
        if (closedSession != null) {
            content.getChildren().add(summaryPane(closedSession));
        }
        content.getChildren().add(openForm());
    }

    private Node openPane(CashSession session) {
        Button close = new Button();
        close.textProperty().bind(strings.bind("cash.close"));
        close.getStyleClass().add("cash-close");
        close.setOnAction(event -> closeSession(session));

        VBox pane = new VBox(12,
                sectionTitle("cash.session"),
                new VBox(6,
                        row("cash.businessDate", session.businessDate().toString()),
                        row("cash.openedAt", timeOf(session.openedAt())),
                        row("cash.openingFloat", strings.money(session.openingFloatPaisa()))),
                close);
        pane.getStyleClass().addAll("surface", "cash-pane");
        pane.setMaxWidth(560);
        return pane;
    }

    private Node summaryPane(CashSession session) {
        VBox rows = new VBox(6,
                row("cash.businessDate", session.businessDate().toString()),
                row("cash.expected", moneyText(session.expectedCashPaisa())),
                row("cash.counted", moneyText(session.countedCashPaisa())),
                row("cash.difference", moneyText(session.differencePaisa())));
        if (session.note() != null) {
            rows.getChildren().add(row("cash.note", session.note()));
        }

        VBox pane = new VBox(12, sectionTitle("cash.summary"), rows);
        pane.getStyleClass().addAll("surface", "cash-pane", "cash-summary");
        pane.setMaxWidth(520);
        return pane;
    }

    private Node openForm() {
        floatField.setPromptText("0.00");
        floatField.setPrefColumnCount(8);
        floatField.getStyleClass().add("cash-float");

        Label floatLabel = new Label();
        floatLabel.textProperty().bind(strings.bind("cash.openingFloat"));

        floatError.getStyleClass().add("error-text");
        floatError.setVisible(false);
        floatError.setManaged(false);

        Button open = new Button();
        open.textProperty().bind(strings.bind("cash.open"));
        open.getStyleClass().add("cash-open");
        open.setOnAction(event -> submitOpenSession());

        HBox formRow = new HBox(8, floatLabel, floatField, open);
        formRow.setAlignment(Pos.CENTER_LEFT);

        VBox pane = new VBox(10, sectionTitle("cash.open"), hintLabel("cash.open.hint"), formRow, floatError);
        pane.getStyleClass().addAll("surface", "cash-pane");
        pane.setMaxWidth(520);
        return pane;
    }

    // --- actions --------------------------------------------------------------

    private void submitOpenSession() {
        Long floatPaisa = parse(floatField.getText(), "cash.error.floatInvalid");
        if (floatPaisa == null) {
            return;
        }
        worker.submit(() -> {
            try {
                CashSession session = cash.open(floatPaisa);
                Platform.runLater(() -> {
                    openSession = session;
                    closedSession = null;
                    floatField.clear();
                    showError(null);
                    render();
                });
            } catch (RuntimeException failure) {
                report(failure, null);
            }
        });
    }

    private void closeSession(CashSession session) {
        worker.submit(() -> {
            try {
                ClosePreview preview = cash.previewClose(session.id());
                Platform.runLater(() -> askClose(preview));
            } catch (RuntimeException failure) {
                report(failure, null);
            }
        });
    }

    private void askClose(ClosePreview preview) {
        TextField counted = new TextField();
        counted.setPromptText("0.00");
        counted.getStyleClass().add("cash-counted");
        TextField note = new TextField();

        Label error = new Label();
        error.getStyleClass().add("error-text");
        error.setVisible(false);
        error.setManaged(false);

        VBox form = new VBox(8,
                new Label(strings.text("cash.close.hint")),
                row("cash.expected", strings.money(preview.expectedCashPaisa())),
                new Label(strings.text("cash.counted")), counted,
                new Label(strings.text("cash.note")), note,
                error);
        if (preview.activeOrderCount() > 0) {
            form.getChildren().add(hintLabel("cash.warn.activeOrders"));
        }
        if (preview.businessDateRolledOver()) {
            form.getChildren().add(hintLabel("cash.warn.rollover"));
        }
        form.setPadding(new Insets(12));

        ButtonType save = new ButtonType(strings.text("menu.save"), ButtonBar.ButtonData.OK_DONE);
        Dialog<String> dialog = new Dialog<>();
        dialog.initOwner(getScene() == null ? null : getScene().getWindow());
        dialog.setTitle(strings.text("cash.close.title"));
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().setMinWidth(380);
        dialog.getDialogPane().getButtonTypes().addAll(
                save, new ButtonType(strings.text("menu.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE));

        Node saveButton = dialog.getDialogPane().lookupButton(save);
        saveButton.addEventFilter(ActionEvent.ACTION, event -> {
            if (!isAmount(counted.getText(), error)) {
                event.consume();
            }
        });
        dialog.setResultConverter(chosen -> chosen == save
                ? (counted.getText().isBlank() ? "0" : counted.getText().trim())
                : null);

        Platform.runLater(counted::requestFocus);
        dialog.showAndWait().ifPresent(text -> saveClose(preview, text, note.getText().trim()));
    }

    private void saveClose(ClosePreview preview, String countedText, String note) {
        long counted = Money.parsePaisa(countedText);
        worker.submit(() -> {
            try {
                CashSession closed = cash.close(preview.sessionId(), counted, note);
                Platform.runLater(() -> {
                    openSession = null;
                    closedSession = closed;
                    render();
                });
            } catch (RuntimeException failure) {
                report(failure, null);
            }
        });
    }

    // --- helpers --------------------------------------------------------------

    /** @return paisa, or null after showing why the typed amount is not usable */
    private Long parse(String text, String errorKey) {
        try {
            long paisa = Money.parsePaisa(text.isBlank() ? "0" : text);
            if (paisa < 0) {
                showError(errorKey);
                return null;
            }
            showError(null);
            return paisa;
        } catch (ArithmeticException | NumberFormatException invalid) {
            showError(errorKey);
            return null;
        }
    }

    /** @return whether the typed count is a usable, nonnegative amount */
    private boolean isAmount(String text, Label error) {
        try {
            if (Money.parsePaisa(text.isBlank() ? "0" : text) >= 0) {
                return true;
            }
        } catch (ArithmeticException | NumberFormatException invalid) {
            // fall through to the message
        }
        error.setText(strings.text("cash.error.countInvalid"));
        error.setVisible(true);
        error.setManaged(true);
        return false;
    }

    private void showError(String key) {
        boolean visible = key != null;
        floatError.setText(visible ? strings.text(key) : "");
        floatError.setVisible(visible);
        floatError.setManaged(visible);
    }

    private String timeOf(String openedAt) {
        try {
            return OffsetDateTime.parse(openedAt).format(TIME);
        } catch (RuntimeException unexpected) {
            return openedAt;
        }
    }

    private String moneyText(Long paisa) {
        return strings.money(paisa == null ? 0 : paisa);
    }

    private Node row(String key, String value) {
        Label label = new Label();
        label.textProperty().bind(strings.bind(key));
        Label amount = new Label(value);
        amount.getStyleClass().addAll("cash-value", "mono");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox line = new HBox(8, label, spacer, amount);
        line.setAlignment(Pos.CENTER_LEFT);
        return line;
    }

    private Label sectionTitle(String key) {
        Label label = new Label();
        label.textProperty().bind(strings.bind(key));
        label.getStyleClass().add("section-title");
        return label;
    }

    private Label hintLabel(String key) {
        Label label = new Label();
        label.textProperty().bind(strings.bind(key));
        label.getStyleClass().add("hint");
        label.setWrapText(true);
        return label;
    }

    private void report(RuntimeException failure, String fallbackKey) {
        String key = fallbackKey;
        if (key == null) {
            key = failure instanceof CashException cashFailure
                    ? switch (cashFailure.reason()) {
                        case FLOAT_INVALID -> "cash.error.floatInvalid";
                        case COUNT_INVALID -> "cash.error.countInvalid";
                        case ALREADY_OPEN -> "cash.error.alreadyOpen";
                        case NOT_FOUND -> "cash.error.notFound";
                        case ALREADY_CLOSED -> "cash.error.alreadyClosed";
                    }
                    : "cash.error.generic";
        }
        String message = key;
        Platform.runLater(() -> {
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle(strings.text("cash.error.title"));
            alert.setHeaderText(strings.text(message));
            alert.getDialogPane().setMinWidth(360);
            alert.showAndWait();
        });
    }
}
