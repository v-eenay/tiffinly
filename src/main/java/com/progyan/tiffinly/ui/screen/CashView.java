package com.progyan.tiffinly.ui.screen;

import com.progyan.tiffinly.cash.CashException;
import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.cash.CashSession;
import com.progyan.tiffinly.cash.ClosePreview;
import com.progyan.tiffinly.ui.component.Dialogs;
import com.progyan.tiffinly.ui.component.EmptyState;
import com.progyan.tiffinly.ui.component.Skeleton;
import com.progyan.tiffinly.ui.format.Money;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.icons.Icon;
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
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/**
 * Cash: open the day's session with its float, close it against a counted drawer, and
 * see the difference.
 *
 * <p>Service calls run on a background thread. The close dialog shows the expected
 * cash plus the warnings the service returns (unfinished orders, a session that
 * outlived the business-day cutoff); the close itself recalculates inside its
 * transaction. No business rule lives here.
 */
public final class CashView extends BorderPane implements ShownView {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final Strings strings;
    private final CashService cash;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "cash-screen");
        thread.setDaemon(true);
        return thread;
    });

    private final GridPane columns = new GridPane();
    private final TextField floatField = new TextField();
    private final Label floatError = new Label();
    private final Label expectedValue = new Label();
    private final Label activeOrdersValue = new Label();

    private CashSession openSession;
    private CashSession closedSession;
    private ClosePreview preview;

    public CashView(Strings strings, CashService cash) {
        this.strings = strings;
        this.cash = cash;

        expectedValue.getStyleClass().addAll("kpi-value", "mono");
        activeOrdersValue.getStyleClass().addAll("cash-value", "mono");

        ColumnConstraints left = new ColumnConstraints();
        left.setPercentWidth(50);
        ColumnConstraints right = new ColumnConstraints();
        right.setPercentWidth(50);
        columns.getColumnConstraints().addAll(left, right);
        columns.setHgap(16);
        columns.setMaxWidth(1280);
        columns.setAlignment(Pos.TOP_LEFT);

        getStyleClass().add("cash");
        setTop(header());
        setCenter(Skeleton.rows(5));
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

    /** The shell calls this when the screen is shown, so a sale in POS shows at once. */
    @Override
    public void onShown() {
        load(false);
    }

    private void load() {
        load(true);
    }

    /** The first read shows the skeleton; a later read keeps the screen in place. */
    private void load(boolean first) {
        if (first) {
            setCenter(Skeleton.rows(5));
        }
        worker.submit(() -> {
            try {
                CashSession current = cash.currentSession().orElse(null);
                Platform.runLater(() -> {
                    openSession = current;
                    render();
                });
            } catch (RuntimeException failure) {
                if (first) {
                    report(failure, "cash.error.load");
                } else {
                    Platform.runLater(this::showLoadFailure);
                }
            }
        });
    }

    /** A load failure takes the skeleton away and offers Retry on the screen itself. */
    private void showLoadFailure() {
        Button retry = new Button(strings.text("common.retry"));
        retry.getStyleClass().add("button");
        retry.setOnAction(event -> load());
        setCenter(new EmptyState(strings, Icon.BANKNOTE,
                "cash.load.failedTitle", "cash.load.failed", retry));
    }

    private void render() {
        if (getCenter() != columns) {
            setCenter(columns);
        }
        columns.getChildren().clear();
        Node left;
        Node right;
        if (openSession != null) {
            left = openPane(openSession);
            right = overviewPane(openSession);
        } else if (closedSession != null) {
            left = summaryPane(closedSession);
            right = openForm();
        } else {
            // Nothing to compare yet, so one card holds the open form. Two cards would
            // repeat the same instruction and leave a hollow box beside it.
            left = openForm();
            right = null;
        }
        grow(left);
        columns.add(left, 0, 0);
        if (right == null) {
            GridPane.setColumnSpan(left, 2);
        } else {
            grow(right);
            columns.add(right, 1, 0);
        }
    }

    private static void grow(Node node) {
        if (node instanceof Region region) {
            region.setMaxWidth(Double.MAX_VALUE);
            GridPane.setHgrow(region, Priority.ALWAYS);
        }
    }

    /** The open session's expected cash and unfinished orders, worked out by the service. */
    private Node overviewPane(CashSession session) {
        if (preview == null || !session.id().equals(preview.sessionId())) {
            loadPreview(session);
        }
        showPreview();

        VBox pane = new VBox(12,
                sectionTitle("cash.overview"),
                new VBox(4, boundLabel("cash.expected", "field-label"), expectedValue),
                valueRow("cash.activeOrders", activeOrdersValue),
                hintLabel("cash.preview.hint"));
        pane.getStyleClass().addAll("surface", "cash-pane", "cash-overview");
        return pane;
    }

    private void loadPreview(CashSession session) {
        preview = null;
        worker.submit(() -> {
            try {
                ClosePreview loaded = cash.previewClose(session.id());
                Platform.runLater(() -> {
                    if (openSession == null || !openSession.id().equals(session.id())) {
                        return;
                    }
                    preview = loaded;
                    if (preview != null) {
                        showPreview();
                    }
                });
            } catch (RuntimeException failure) {
                // The close dialog reports a real failure; the overview stays quiet.
            }
        });
    }

    private void showPreview() {
        if (preview == null) {
            expectedValue.setText("\u2026");
            activeOrdersValue.setText("\u2026");
            return;
        }
        expectedValue.setText(strings.money(preview.expectedCashPaisa()));
        activeOrdersValue.setText(Integer.toString(preview.activeOrderCount()));
    }

    private Node openPane(CashSession session) {
        Button close = new Button();
        close.textProperty().bind(strings.bind("cash.close"));
        close.getStyleClass().addAll("button", "action-primary", "cash-close");
        close.setOnAction(event -> closeSession(session));

        VBox pane = new VBox(12,
                sectionTitle("cash.session"),
                new VBox(6,
                        row("cash.businessDate", session.businessDate().toString()),
                        row("cash.openedAt", timeOf(session.openedAt())),
                        row("cash.openingFloat", strings.money(session.openingFloatPaisa()))),
                close);
        pane.getStyleClass().addAll("surface", "cash-pane");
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
        return pane;
    }

    private Node openForm() {
        floatField.setPromptText("0.00");
        floatField.setPrefColumnCount(8);
        floatField.getStyleClass().addAll("text-field", "cash-float");

        Label floatLabel = new Label();
        floatLabel.textProperty().bind(strings.bind("cash.openingFloat"));
        floatLabel.setLabelFor(floatField);
        floatField.accessibleTextProperty().bind(floatLabel.textProperty());

        floatError.getStyleClass().add("error-text");
        floatError.accessibleTextProperty().bind(floatError.textProperty());
        floatError.setVisible(false);
        floatError.setManaged(false);

        Button open = new Button();
        open.textProperty().bind(strings.bind("cash.open"));
        open.getStyleClass().addAll("button", "action-primary", "cash-open");
        open.setOnAction(event -> submitOpenSession());

        HBox formRow = new HBox(8, floatLabel, floatField, open);
        formRow.setAlignment(Pos.CENTER_LEFT);

        VBox pane = new VBox(10, sectionTitle("cash.open"), hintLabel("cash.open.hint"), formRow, floatError);
        pane.getStyleClass().addAll("surface", "cash-pane");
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
        counted.getStyleClass().addAll("text-field", "cash-counted");
        TextField note = new TextField();
        note.getStyleClass().add("text-field");

        Label error = new Label();
        error.getStyleClass().add("error-text");
        error.accessibleTextProperty().bind(error.textProperty());
        error.setVisible(false);
        error.setManaged(false);

        Label countedLabel = new Label(strings.text("cash.counted"));
        countedLabel.setLabelFor(counted);
        counted.setAccessibleText(countedLabel.getText());
        Label noteLabel = new Label(strings.text("cash.note"));
        noteLabel.setLabelFor(note);
        note.setAccessibleText(noteLabel.getText());

        VBox form = new VBox(8,
                new Label(strings.text("cash.close.hint")),
                row("cash.expected", strings.money(preview.expectedCashPaisa())),
                countedLabel, counted,
                noteLabel, note,
                error);
        if (preview.activeOrderCount() > 0) {
            form.getChildren().add(hintLabel("cash.warn.activeOrders"));
        }
        if (preview.businessDateRolledOver()) {
            form.getChildren().add(hintLabel("cash.warn.rollover"));
        }
        form.setPadding(new Insets(12));

        ButtonType save = new ButtonType(strings.text("menu.save"), ButtonBar.ButtonData.OK_DONE);
        Dialog<String> dialog = Dialogs.form(owner(), strings.text("cash.close.title"), form,
                save, Dialogs.cancel(strings.text("menu.cancel")), "action-primary");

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

    private Window owner() {
        return getScene() == null ? null : getScene().getWindow();
    }

    private Node row(String key, String value) {
        Label amount = new Label(value);
        amount.getStyleClass().addAll("cash-value", "mono");
        return valueRow(key, amount);
    }

    private Node valueRow(String key, Label value) {
        Label label = new Label();
        label.textProperty().bind(strings.bind(key));
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox line = new HBox(8, label, spacer, value);
        line.setAlignment(Pos.CENTER_LEFT);
        return line;
    }

    private Label boundLabel(String key, String styleClass) {
        Label label = new Label();
        label.textProperty().bind(strings.bind(key));
        label.getStyleClass().add(styleClass);
        return label;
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
            Alert alert = Dialogs.alert(Alert.AlertType.ERROR, owner(),
                    strings.text("cash.error.title"), strings.text(message));
            if ("cash.error.load".equals(message)) {
                showLoadFailure();
                ButtonType retry = new ButtonType(
                        strings.text("common.retry"), ButtonBar.ButtonData.OK_DONE);
                ButtonType close = new ButtonType(
                        strings.text("menu.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE);
                alert.getButtonTypes().setAll(retry, close);
                Dialogs.styleButton(alert.getDialogPane(), retry, "action-primary");
                if (alert.showAndWait().filter(chosen -> chosen == retry).isPresent()) {
                    load();
                }
                return;
            }
            alert.showAndWait();
        });
    }
}
