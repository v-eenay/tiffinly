package com.progyan.tiffinly.ui.screen;

import com.progyan.tiffinly.hardware.audio.AnnouncementService;
import com.progyan.tiffinly.hardware.printer.PrintService;
import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderException;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.PaymentStatus;
import com.progyan.tiffinly.payments.PaymentException;
import com.progyan.tiffinly.payments.PaymentMethod;
import com.progyan.tiffinly.payments.PaymentService;
import com.progyan.tiffinly.ui.component.Dialogs;
import com.progyan.tiffinly.ui.component.EmptyState;
import com.progyan.tiffinly.ui.component.PaymentDialog;
import com.progyan.tiffinly.ui.component.RefundDialog;
import com.progyan.tiffinly.ui.component.Skeleton;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.icons.Icon;
import com.progyan.tiffinly.ui.icons.Lucide;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.stream.Collectors;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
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
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.Duration;

/**
 * Orders, running on the saved orders: the active list, a status filter, a token or
 * order-number search, and the actions the order and payment rules allow.
 *
 * <p>Every service call runs off the JavaFX thread and the list is read again after
 * it, so the screen never shows a state the database does not have. Pay records the
 * full amount with the chosen method; Refund needs a reason and uses an open cash
 * session; Complete asks before completing an unpaid order; Cancel needs a reason.
 * Reprint and Announce stay separate from the order: a printer or speaker failure is
 * a short warning and never changes saved data.
 */
public final class OrdersView extends BorderPane implements ShownView {

    private final Strings strings;
    private final OrderService orders;
    private final PaymentService payments;
    private final PrintService printService;
    private final AnnouncementService announcements;
    private final PaymentMethod defaultMethod;
    private final Runnable openBoard;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "orders-screen");
        thread.setDaemon(true);
        return thread;
    });

    private final TextField search = new TextField();
    private final ToggleGroup filterGroup = new ToggleGroup();
    private final TableView<Order> table = new TableView<>();
    private final Button payButton = new Button();
    private final Button refundButton = new Button();
    private final Button readyButton = new Button();
    private final Button completeButton = new Button();
    private final Button cancelButton = new Button();
    private final Button reprintButton = new Button();
    private final Button announceButton = new Button();
    private final Label printBanner = new Label();
    private final Label audioWarning = new Label();
    private final Label context = new Label();
    private final HBox notice = new HBox(8);
    private final Label noticeText = new Label();
    private final Button undoButton = new Button();

    private PauseTransition noticeTimer;
    private List<Order> loaded = List.of();
    private OrderStatus filter;
    private String selectedId;
    private boolean busy;
    private boolean loadedOnce;
    private boolean loadFailed;

    public OrdersView(Strings strings, OrderService orders, PaymentService payments,
                      PrintService printService, AnnouncementService announcements,
                      PaymentMethod defaultMethod, Runnable openBoard) {
        this.strings = strings;
        this.orders = orders;
        this.payments = payments;
        this.printService = printService;
        this.announcements = announcements;
        this.defaultMethod = defaultMethod;
        this.openBoard = openBoard;

        getStyleClass().add("orders");
        setTop(header());
        setCenter(body());

        strings.localeProperty().addListener((observable, previous, current) -> {
            search.setPromptText(strings.text("orders.search.prompt"));
            table.refresh();
            render();
        });
        // Hardware state lives behind services without a callback, so a cheap poll
        // keeps the two small warnings honest.
        Timeline poll = new Timeline(new KeyFrame(Duration.seconds(2), event -> {
            refreshPrintBanner();
            refreshAudioWarning();
        }));
        poll.setCycleCount(Timeline.INDEFINITE);
        poll.play();
        refresh();
    }

    /** Ctrl+F on this screen. */
    public void focusSearch() {
        search.requestFocus();
        search.selectAll();
    }

    @Override
    public void onShown() {
        refresh();
    }

    /** Reads the active orders again; the shell calls this when the screen is shown. */
    public void refresh() {
        if (!loadedOnce) {
            table.setPlaceholder(Skeleton.rows(6));
        }
        worker.submit(() -> {
            try {
                List<Order> active = orders.activeOrders();
                Platform.runLater(() -> {
                    loaded = active;
                    loadedOnce = true;
                    loadFailed = false;
                    render();
                });
            } catch (RuntimeException failure) {
                Platform.runLater(() -> {
                    loadFailed = true;
                    notifyUser(strings.text("orders.error.load"));
                    render();
                });
            }
        });
    }

    private Node header() {
        Label title = boundLabel("nav.orders", "view-title");
        context.getStyleClass().add("view-subtitle");
        VBox heading = new VBox(2, title, context);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        reprintButton.textProperty().bind(strings.bind("orders.reprint"));
        reprintButton.setGraphic(Lucide.icon(Icon.PRINTER, 16));
        reprintButton.getStyleClass().addAll("button", "reprint-order");
        reprintButton.setDisable(true);
        reprintButton.setOnAction(event -> reprintSelected());

        announceButton.textProperty().bind(strings.bind("orders.announce"));
        announceButton.setGraphic(Lucide.icon(Icon.VOLUME, 16));
        announceButton.getStyleClass().addAll("button", "announce-order");
        announceButton.setDisable(true);
        announceButton.setOnAction(event -> announceSelected());

        Button board = new Button();
        board.textProperty().bind(strings.bind("board.open"));
        board.setGraphic(Lucide.icon(Icon.MONITOR, 16));
        board.getStyleClass().add("button");
        board.setOnAction(event -> openBoard.run());

        HBox header = new HBox(10, heading, spacer, reprintButton, announceButton, board);
        header.getStyleClass().add("view-header");
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private Node body() {
        search.setPromptText(strings.text("orders.search.prompt"));
        search.getStyleClass().addAll("text-field", "order-search");
        search.accessibleTextProperty().bind(strings.bind("orders.search.prompt"));
        search.setPrefColumnCount(20);
        search.textProperty().addListener((observable, previous, current) -> render());
        HBox.setHgrow(search, Priority.ALWAYS);

        Label searchKey = new Label("Ctrl+F");
        searchKey.getStyleClass().add("shortcut");
        HBox filters = new HBox(8, filterBar(), search, searchKey);
        filters.setAlignment(Pos.CENTER_LEFT);

        table.getStyleClass().add("orders-table");
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        TableColumn<Order, String> orderNo = column("orders.orderNo", 175, Order::orderNo);
        TableColumn<Order, String> total = column("orders.total", 105,
                order -> strings.money(order.totalPaisa()));
        orderNo.setStyle("-fx-font-family: 'IBM Plex Mono'; -fx-font-size: 12px;");
        total.setStyle("-fx-font-family: 'IBM Plex Mono';");
        table.getColumns().setAll(List.of(
                column("orders.token", 70, OrdersView::tokenLabel),
                orderNo,
                column("orders.items", 260, OrdersView::itemsSummary),
                total,
                paymentColumn(),
                statusColumn()));
        // A reload replaces the items and clears the selection for a moment; keep the
        // remembered id so the same order is selected again after the new rows arrive.
        table.getSelectionModel().selectedItemProperty().addListener(
                (observable, previous, selected) -> {
                    if (selected != null) {
                        selectedId = selected.id();
                    }
                    updateActions();
                });
        VBox.setVgrow(table, Priority.ALWAYS);

        notice.getStyleClass().add("notice");
        notice.setAlignment(Pos.CENTER_LEFT);
        noticeText.getStyleClass().add("notice-text");
        noticeText.accessibleTextProperty().bind(noticeText.textProperty());
        undoButton.textProperty().bind(strings.bind("orders.undo"));
        undoButton.getStyleClass().add("button");
        notice.getChildren().addAll(noticeText, undoButton);
        notice.setVisible(false);
        notice.setManaged(false);

        Label hardwareNote = boundLabel("orders.announceNote", "hint");
        hardwareNote.getStyleClass().add("hardware-note");
        hardwareNote.setWrapText(true);

        printBanner.getStyleClass().addAll("notice", "print-banner");
        printBanner.setMaxWidth(Double.MAX_VALUE);
        printBanner.setWrapText(true);
        printBanner.setVisible(false);
        printBanner.setManaged(false);

        audioWarning.getStyleClass().addAll("notice", "audio-warning");
        audioWarning.setMaxWidth(Double.MAX_VALUE);
        audioWarning.setWrapText(true);
        audioWarning.setVisible(false);
        audioWarning.setManaged(false);

        refreshPrintBanner();
        refreshAudioWarning();

        return new VBox(10, hardwareNote, printBanner, audioWarning, filters, notice, table,
                actionBar());
    }

    private Node filterBar() {
        HBox bar = new HBox(6);
        bar.getStyleClass().add("filter-bar");
        filterButton(bar, "orders.filter.all", null);
        filterButton(bar, "orders.filter.pending", OrderStatus.PENDING);
        filterButton(bar, "orders.filter.preparing", OrderStatus.PREPARING);
        filterButton(bar, "orders.filter.ready", OrderStatus.READY);
        filterGroup.selectedToggleProperty().addListener((observable, previous, selected) -> {
            if (selected == null) {
                filterGroup.selectToggle(previous);
            } else {
                filter = (OrderStatus) selected.getUserData();
                render();
            }
        });
        return bar;
    }

    private void filterButton(HBox bar, String key, OrderStatus status) {
        ToggleButton button = new ToggleButton();
        button.textProperty().bind(strings.bind(key));
        button.getStyleClass().add("filter-button");
        button.setUserData(status);
        button.setToggleGroup(filterGroup);
        if (status == null) {
            button.setSelected(true);
        }
        bar.getChildren().add(button);
    }

    private TableColumn<Order, String> column(String key, double width,
                                              Function<Order, String> value) {
        TableColumn<Order, String> column = new TableColumn<>();
        column.textProperty().bind(strings.bind(key));
        column.setPrefWidth(width);
        column.setSortable(false);
        column.setCellValueFactory(data -> new ReadOnlyStringWrapper(value.apply(data.getValue())));
        return column;
    }

    /** Payment is a separate axis from preparation, so it gets its own chip column. */
    private TableColumn<Order, String> paymentColumn() {
        TableColumn<Order, String> column = new TableColumn<>();
        column.textProperty().bind(strings.bind("orders.payment"));
        column.setPrefWidth(100);
        column.setSortable(false);
        column.setCellValueFactory(data ->
                new ReadOnlyStringWrapper(data.getValue().paymentStatus().name()));
        column.setCellFactory(ignored -> new TableCell<>() {
            private final Label chip = new Label();

            @Override
            protected void updateItem(String value, boolean empty) {
                super.updateItem(value, empty);
                if (empty || value == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                PaymentStatus status = PaymentStatus.valueOf(value);
                String name = status.name().toLowerCase(Locale.ROOT);
                chip.setText(strings.text("pay." + name));
                chip.setAccessibleText(chip.getText());
                chip.getStyleClass().setAll("status-chip", "payment-chip", "payment-" + name);
                setGraphic(chip);
                setText(null);
            }
        });
        return column;
    }

    private TableColumn<Order, String> statusColumn() {
        TableColumn<Order, String> column = new TableColumn<>();
        column.textProperty().bind(strings.bind("orders.status"));
        column.setPrefWidth(110);
        column.setSortable(false);
        column.setCellValueFactory(data -> new ReadOnlyStringWrapper(data.getValue().status().name()));
        column.setCellFactory(ignored -> new TableCell<>() {
            private final Label chip = new Label();

            @Override
            protected void updateItem(String value, boolean empty) {
                super.updateItem(value, empty);
                if (empty || value == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                OrderStatus status = OrderStatus.valueOf(value);
                String name = status.name().toLowerCase(Locale.ROOT);
                chip.setText(strings.text("status." + name));
                chip.setAccessibleText(chip.getText());
                chip.getStyleClass().setAll("status-chip", "status-" + name);
                setGraphic(chip);
                setText(null);
            }
        });
        return column;
    }

    private Node actionBar() {
        payButton.textProperty().bind(strings.bind("orders.pay"));
        payButton.getStyleClass().addAll("button", "pay-order");
        payButton.setDisable(true);
        payButton.setOnAction(event -> askPay());

        refundButton.textProperty().bind(strings.bind("orders.refund"));
        refundButton.getStyleClass().addAll("button", "refund-order");
        refundButton.setDisable(true);
        refundButton.setOnAction(event -> askRefund());

        readyButton.textProperty().bind(strings.bind("orders.markReady"));
        readyButton.getStyleClass().addAll("button", "action-primary", "mark-ready");
        readyButton.setDisable(true);
        readyButton.setOnAction(event -> moveSelected(OrderStatus.READY, null, false));

        completeButton.textProperty().bind(strings.bind("orders.complete"));
        completeButton.getStyleClass().addAll("button", "action-primary", "complete-order");
        completeButton.setDisable(true);
        completeButton.setOnAction(event -> askComplete());

        cancelButton.textProperty().bind(strings.bind("orders.cancel"));
        cancelButton.getStyleClass().addAll("button", "action-danger", "cancel-order");
        cancelButton.setDisable(true);
        cancelButton.setOnAction(event -> askCancel());

        HBox actions = new HBox(8, payButton, refundButton, readyButton, completeButton,
                cancelButton);
        actions.setAlignment(Pos.CENTER_LEFT);
        return actions;
    }

    // --- rendering ------------------------------------------------------------

    private void render() {
        String needle = search.getText() == null
                ? ""
                : search.getText().trim().toLowerCase(Locale.ROOT);
        List<Order> rows = loaded.stream()
                .filter(order -> filter == null || order.status() == filter)
                .filter(order -> matches(order, needle))
                .sorted(Comparator.comparingInt(Order::tokenNo).reversed())
                .toList();

        context.setText(String.format(strings.text("orders.context"), loaded.size()));
        table.setItems(FXCollections.observableArrayList(rows));
        if (selectedId != null) {
            rows.stream()
                    .filter(order -> order.id().equals(selectedId))
                    .findFirst()
                    .ifPresent(order -> table.getSelectionModel().select(order));
        }
        table.setPlaceholder(placeholder());
        updateActions();
    }

    private static boolean matches(Order order, String needle) {
        if (needle.isEmpty()) {
            return true;
        }
        return tokenLabel(order).contains(needle)
                || Integer.toString(order.tokenNo()).equals(needle)
                || order.orderNo().toLowerCase(Locale.ROOT).contains(needle);
    }

    private Node placeholder() {
        // The first read owns the space; a failed read offers the next action.
        if (loadFailed) {
            Button retry = new Button(strings.text("common.retry"));
            retry.getStyleClass().addAll("button", "orders-retry");
            retry.setOnAction(event -> refresh());
            EmptyState failed = new EmptyState(strings, Icon.CLIPBOARD_LIST,
                    "orders.load.failedTitle", "orders.error.load", retry);
            failed.setPrefHeight(240);
            return failed;
        }
        if (!loadedOnce) {
            return Skeleton.rows(6);
        }
        boolean anyActive = !loaded.isEmpty();
        Node action = null;
        if (anyActive && (filter != null || !search.getText().isBlank())) {
            Button clear = new Button(strings.text("orders.clearFilters"));
            clear.getStyleClass().add("button");
            clear.setOnAction(event -> {
                search.clear();
                filterGroup.selectToggle(filterGroup.getToggles().getFirst());
                render();
            });
            action = clear;
        }
        EmptyState state = new EmptyState(strings, Icon.CLIPBOARD_LIST,
                anyActive ? "orders.noneTitle" : "orders.emptyTitle",
                anyActive ? "orders.none" : "orders.empty", action);
        state.setPrefHeight(240);
        return state;
    }

    private void updateActions() {
        Order order = selectedOrder();
        OrderStatus status = order == null ? null : order.status();
        // One action at a time: a second click on Pay must not send a second payment.
        readyButton.setDisable(busy || status != OrderStatus.PENDING
                && status != OrderStatus.PREPARING);
        completeButton.setDisable(busy || status != OrderStatus.READY);
        cancelButton.setDisable(busy || order == null);
        reprintButton.setDisable(busy || order == null);
        announceButton.setDisable(busy || status != OrderStatus.READY);
        payButton.setDisable(busy || order == null
                || order.paymentStatus() == PaymentStatus.PAID
                || status == OrderStatus.CANCELLED);
        refundButton.setDisable(busy || order == null
                || order.paymentStatus() != PaymentStatus.PAID);
    }

    private void setBusy(boolean value) {
        busy = value;
        updateActions();
    }

    private void refreshPrintBanner() {
        boolean failed = printService.hasFailures();
        printBanner.setVisible(failed);
        printBanner.setManaged(failed);
        if (failed) {
            printBanner.setText(String.format(strings.text("orders.print.failed"),
                    Math.max(1, printService.failedOrderCount())));
        }
    }

    private void refreshAudioWarning() {
        boolean failed = announcements.hasFailure();
        audioWarning.setVisible(failed);
        audioWarning.setManaged(failed);
        if (failed) {
            audioWarning.setText(strings.text("orders.audio.failed"));
        }
    }

    // --- printing and announcing ----------------------------------------------

    /** Ctrl+P on this screen: reprint the selected order, if there is one. */
    public void reprintFromKeyboard() {
        if (selectedOrder() != null) {
            reprintSelected();
        }
    }

    private void reprintSelected() {
        Order order = selectedOrder();
        if (order == null) {
            return;
        }
        if (busy) {
            return;
        }
        setBusy(true);
        worker.submit(() -> {
            String key;
            try {
                printService.reprint(order.id());
                key = "orders.reprintDone";
            } catch (RuntimeException failure) {
                key = "orders.reprintFailed";
            }
            String message = strings.text(key);
            Platform.runLater(() -> {
                setBusy(false);
                notifyUser(message);
            });
        });
    }

    private void announceSelected() {
        Order order = selectedOrder();
        if (order == null) {
            return;
        }
        announce(order);
    }

    /** Ctrl+R: announce the selected ready order, or repeat the last sentence. */
    public void announceFromKeyboard() {
        Order order = selectedOrder();
        if (order != null && order.status() == OrderStatus.READY) {
            announce(order);
        } else {
            announcements.repeat();
        }
    }

    /** Queues the ready announcement; the speaker runs on its own worker. */
    void announce(Order order) {
        announcements.announce(order.tokenNo());
        notifyUser(String.format(strings.text("orders.notice.announced"), tokenLabel(order)));
    }

    // --- paying and refunding -------------------------------------------------

    private void askPay() {
        Order order = selectedOrder();
        if (order == null) {
            return;
        }
        PaymentDialog.ask(owner(), strings, order.totalPaisa(), defaultMethod).ifPresent(entry ->
                pay(order, entry.method(), entry.reference()));
    }

    /** Records the full payment; the service takes the amount from the saved order. */
    void pay(Order order, PaymentMethod method, String reference) {
        if (busy) {
            return;
        }
        setBusy(true);
        worker.submit(() -> {
            try {
                payments.pay(order.id(), method, reference);
                String message = String.format(
                        strings.text("orders.notice.paid"), tokenLabel(order));
                Platform.runLater(() -> {
                    setBusy(false);
                    notifyUser(message);
                    refresh();
                });
            } catch (PaymentException rejected) {
                String key = switch (rejected.reason()) {
                    case SESSION_REQUIRED -> "orders.error.session";
                    case ORDER_CANCELLED -> "orders.error.cancelled";
                    case ALREADY_PAID -> "orders.error.alreadyPaid";
                    case STATUS_CONFLICT -> "orders.error.status";
                    case BUSY -> "orders.error.busy";
                    default -> "orders.error.payment";
                };
                Platform.runLater(() -> {
                    setBusy(false);
                    notifyUser(strings.text(key));
                });
            } catch (RuntimeException failure) {
                Platform.runLater(() -> {
                    setBusy(false);
                    notifyUser(strings.text("orders.error.payment"));
                });
            }
        });
    }

    private void askRefund() {
        Order order = selectedOrder();
        if (order == null) {
            return;
        }
        RefundDialog.ask(owner(), strings, order.totalPaisa())
                .ifPresent(reason -> refund(order, reason));
    }

    /** Refunds the whole payment with its original method and the given reason. */
    void refund(Order order, String reason) {
        if (busy) {
            return;
        }
        setBusy(true);
        worker.submit(() -> {
            try {
                payments.refund(order.id(), reason);
                String message = String.format(
                        strings.text("orders.notice.refunded"), tokenLabel(order));
                Platform.runLater(() -> {
                    setBusy(false);
                    notifyUser(message);
                    refresh();
                });
            } catch (PaymentException rejected) {
                String key = switch (rejected.reason()) {
                    case SESSION_REQUIRED -> "orders.error.session";
                    case NOT_PAID -> "orders.error.notPaid";
                    case STATUS_CONFLICT -> "orders.error.status";
                    case BUSY -> "orders.error.busy";
                    default -> "orders.error.refund";
                };
                Platform.runLater(() -> {
                    setBusy(false);
                    notifyUser(strings.text(key));
                });
            } catch (RuntimeException failure) {
                Platform.runLater(() -> {
                    setBusy(false);
                    notifyUser(strings.text("orders.error.refund"));
                });
            }
        });
    }

    // --- preparation actions --------------------------------------------------

    private Order selectedOrder() {
        return table.getSelectionModel().getSelectedItem();
    }

    private static String itemsSummary(Order order) {
        return order.lines().stream()
                .map(line -> line.quantity() + "\u00D7 " + line.itemName())
                .collect(Collectors.joining(", "));
    }

    private static String tokenLabel(Order order) {
        return "%03d".formatted(order.tokenNo());
    }

    private void askComplete() {
        Order order = selectedOrder();
        if (order == null) {
            return;
        }
        if (order.paymentStatus() == PaymentStatus.UNPAID && !confirmUnpaid()) {
            return;
        }
        moveSelected(OrderStatus.COMPLETED, null, order.paymentStatus() == PaymentStatus.UNPAID);
    }

    private boolean confirmUnpaid() {
        ButtonType complete = new ButtonType(
                strings.text("orders.confirm.yes"), ButtonBar.ButtonData.OK_DONE);
        ButtonType keep = new ButtonType(
                strings.text("orders.confirm.no"), ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert alert = Dialogs.alert(Alert.AlertType.CONFIRMATION, owner(),
                strings.text("orders.confirm.unpaidTitle"),
                strings.text("orders.confirm.unpaidHeader"));
        alert.getButtonTypes().setAll(complete, keep);
        Dialogs.styleButton(alert.getDialogPane(), complete, "action-primary");
        return alert.showAndWait().filter(chosen -> chosen == complete).isPresent();
    }

    private void askCancel() {
        Order order = selectedOrder();
        if (order == null) {
            return;
        }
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
        Dialog<String> dialog = Dialogs.form(owner(), strings.text("orders.cancel.title"), form,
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
        dialog.showAndWait().ifPresent(text -> moveSelected(OrderStatus.CANCELLED, text, false));
    }

    private void moveSelected(OrderStatus next, String reason, boolean unpaidConfirmed) {
        Order order = selectedOrder();
        if (order == null) {
            return;
        }
        OrderStatus previous = order.status();
        if (!previous.canMoveTo(next)) {
            notifyUser(strings.text("orders.error.notAllowed"));
            return;
        }
        change(order, previous, next, reason, unpaidConfirmed, previous);
    }

    /** Applies a guarded change against the state the row shows, then reloads. */
    private void change(Order order, OrderStatus expected, OrderStatus next, String reason,
                        boolean unpaidConfirmed, OrderStatus undoTo) {
        if (busy) {
            return;
        }
        setBusy(true);
        worker.submit(() -> {
            try {
                orders.changeStatus(order.id(), expected, next, reason, unpaidConfirmed);
                String key = switch (next) {
                    case READY -> "orders.notice.ready";
                    case PREPARING -> "orders.notice.preparing";
                    case COMPLETED -> "orders.notice.completed";
                    case CANCELLED -> "orders.notice.cancelled";
                    case PENDING -> "orders.notice.pending";
                };
                String message = String.format(strings.text(key), tokenLabel(order));
                Platform.runLater(() -> {
                    setBusy(false);
                    selectedId = next.terminal() ? null : order.id();
                    showNotice(message, order, next, undoTo);
                    refresh();
                });
            } catch (OrderException rejected) {
                String key = switch (rejected.reason()) {
                    case STALE_STATUS -> "orders.error.status";
                    case NOT_FOUND -> "orders.error.notFound";
                    case REASON_REQUIRED -> "orders.cancel.reasonRequired";
                    case ILLEGAL_TRANSITION -> "orders.error.notAllowed";
                    default -> "orders.error.generic";
                };
                Platform.runLater(() -> {
                    setBusy(false);
                    notifyUser(strings.text(key));
                    refresh();
                });
            } catch (RuntimeException failure) {
                Platform.runLater(() -> {
                    setBusy(false);
                    notifyUser(strings.text("orders.error.generic"));
                });
            }
        });
    }

    private void showNotice(String message, Order order, OrderStatus applied,
                            OrderStatus undoTo) {
        noticeText.setText(message);
        boolean canUndo = undoTo != null && applied.canMoveTo(undoTo);
        undoButton.setVisible(canUndo);
        undoButton.setManaged(canUndo);
        undoButton.setOnAction(event -> {
            change(order, applied, undoTo, null, false, null);
            hideNotice();
        });
        notice.setVisible(true);
        notice.setManaged(true);
        if (noticeTimer != null) {
            noticeTimer.stop();
        }
        noticeTimer = new PauseTransition(Duration.seconds(6));
        noticeTimer.setOnFinished(event -> hideNotice());
        noticeTimer.play();
    }

    private void hideNotice() {
        notice.setVisible(false);
        notice.setManaged(false);
    }

    /** A short confirmation with no Undo, used by pay, refund, announce and reprint. */
    private void notifyUser(String message) {
        noticeText.setText(message);
        undoButton.setVisible(false);
        undoButton.setManaged(false);
        notice.setVisible(true);
        notice.setManaged(true);
        if (noticeTimer != null) {
            noticeTimer.stop();
        }
        noticeTimer = new PauseTransition(Duration.seconds(5));
        noticeTimer.setOnFinished(event -> hideNotice());
        noticeTimer.play();
    }

    private Window owner() {
        return getScene() == null ? null : getScene().getWindow();
    }

    private Label boundLabel(String key, String styleClass) {
        Label label = new Label();
        label.textProperty().bind(strings.bind(key));
        label.getStyleClass().add(styleClass);
        return label;
    }
}
