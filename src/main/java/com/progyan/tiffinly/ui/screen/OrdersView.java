package com.progyan.tiffinly.ui.screen;

import com.progyan.tiffinly.hardware.printer.PrintService;
import com.progyan.tiffinly.ui.component.Dialogs;
import com.progyan.tiffinly.ui.component.EmptyState;
import com.progyan.tiffinly.ui.demo.DemoException;
import com.progyan.tiffinly.ui.icons.Icon;
import com.progyan.tiffinly.ui.icons.Lucide;
import com.progyan.tiffinly.ui.demo.DemoOrder;
import com.progyan.tiffinly.ui.demo.DemoPayment;
import com.progyan.tiffinly.ui.demo.DemoStatus;
import com.progyan.tiffinly.ui.demo.DemoStore;
import com.progyan.tiffinly.ui.i18n.Strings;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.util.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.stream.Collectors;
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
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/**
 * Orders, running on the shared demo store: active orders only, with a status
 * filter, a token or order-number search and the status actions the order rules
 * allow.
 *
 * <p>Complete asks before completing an unpaid order, and cancel requires a reason
 * (the demo keeps no audit history, so the reason is only asked for). Reprint queues
 * a new print job for the selected order; a persistent banner names failed prints.
 * Announcements stay visibly unavailable until the ready-board step.
 */
public final class OrdersView extends BorderPane {

    private final Strings strings;
    private final DemoStore demo;
    private final PrintService printService;
    private final Runnable openBoard;
    private final ExecutorService printWorker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "orders-reprint");
        thread.setDaemon(true);
        return thread;
    });

    private final TextField search = new TextField();
    private final ToggleGroup filterGroup = new ToggleGroup();
    private final TableView<DemoOrder> table = new TableView<>();
    private final Button readyButton = new Button();
    private final Button completeButton = new Button();
    private final Button cancelButton = new Button();
    private final Button reprintButton = new Button();
    private final Label printBanner = new Label();
    private final Label context = new Label();
    private final HBox notice = new HBox(8);
    private final Label noticeText = new Label();
    private final Button undoButton = new Button();

    private PauseTransition noticeTimer;
    private DemoStatus filter;
    private String selectedId;

    public OrdersView(Strings strings, DemoStore demo, PrintService printService,
                      Runnable openBoard) {
        this.strings = strings;
        this.demo = demo;
        this.printService = printService;
        this.openBoard = openBoard;

        getStyleClass().add("orders");
        setTop(header());
        setCenter(body());

        demo.addListener(this::render);
        strings.localeProperty().addListener((observable, previous, current) -> {
            search.setPromptText(strings.text("orders.search.prompt"));
            table.refresh();
            render();
        });
        // The worker changes the failure count off the FX thread; a cheap poll keeps the
        // banner honest without binding the view to the printer.
        Timeline printPoll = new Timeline(
                new KeyFrame(Duration.seconds(2), event -> refreshPrintBanner()));
        printPoll.setCycleCount(Timeline.INDEFINITE);
        printPoll.play();
        render();
    }

    /** Ctrl+F on this screen. */
    public void focusSearch() {
        search.requestFocus();
        search.selectAll();
    }

    private Node header() {
        Label title = boundLabel("nav.orders", "view-title");
        Label chip = boundLabel("ui.demo", "chip");
        chip.accessibleTextProperty().bind(chip.textProperty());
        context.getStyleClass().add("view-subtitle");
        VBox heading = new VBox(2, title, context);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        reprintButton.textProperty().bind(strings.bind("orders.reprint"));
        reprintButton.setGraphic(Lucide.icon(Icon.PRINTER, 16));
        reprintButton.getStyleClass().addAll("button", "reprint-order");
        reprintButton.setDisable(true);
        reprintButton.setOnAction(event -> reprintSelected());

        Button announce = unavailableButton("orders.announce", Icon.VOLUME,
                "orders.announceNote");
        Button board = new Button();
        board.textProperty().bind(strings.bind("board.open"));
        board.setGraphic(Lucide.icon(Icon.MONITOR, 16));
        board.getStyleClass().add("button");
        board.setOnAction(event -> openBoard.run());

        HBox header = new HBox(10, heading, chip, spacer, reprintButton, announce, board);
        header.getStyleClass().add("view-header");
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private Button unavailableButton(String key, Icon icon, String noteKey) {
        Button button = new Button();
        button.textProperty().bind(strings.bind(key));
        button.setGraphic(Lucide.icon(icon, 16));
        button.getStyleClass().add("button");
        button.setDisable(true);
        Tooltip note = new Tooltip();
        note.textProperty().bind(strings.bind(noteKey));
        button.setTooltip(note);
        return button;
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
        TableColumn<DemoOrder, String> orderNo = column("orders.orderNo", 175, DemoOrder::orderNo);
        TableColumn<DemoOrder, String> total = column("orders.total", 105,
                order -> strings.money(order.totalPaisa()));
        orderNo.setStyle("-fx-font-family: 'IBM Plex Mono'; -fx-font-size: 12px;");
        total.setStyle("-fx-font-family: 'IBM Plex Mono';");
        table.getColumns().setAll(List.of(
                column("orders.token", 70, DemoOrder::tokenLabel),
                orderNo,
                column("orders.items", 280, OrdersView::itemsSummary),
                total,
                column("orders.payment", 100, order -> strings.text(order.payment().labelKey())),
                statusColumn()));
        table.getSelectionModel().selectedItemProperty().addListener((observable, previous, selected) -> {
            selectedId = selected == null ? null : selected.id();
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
        refreshPrintBanner();

        VBox body = new VBox(10, hardwareNote, printBanner, filters, notice, table, actionBar());
        return body;
    }

    private Node filterBar() {
        HBox bar = new HBox(6);
        bar.getStyleClass().add("filter-bar");
        filterButton(bar, "orders.filter.all", null);
        filterButton(bar, "orders.filter.pending", DemoStatus.PENDING);
        filterButton(bar, "orders.filter.preparing", DemoStatus.PREPARING);
        filterButton(bar, "orders.filter.ready", DemoStatus.READY);
        filterGroup.selectedToggleProperty().addListener((observable, previous, selected) -> {
            if (selected == null) {
                filterGroup.selectToggle(previous);
            } else {
                filter = (DemoStatus) selected.getUserData();
                render();
            }
        });
        return bar;
    }

    private void filterButton(HBox bar, String key, DemoStatus status) {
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

    private TableColumn<DemoOrder, String> column(String key, double width, Function<DemoOrder, String> value) {
        TableColumn<DemoOrder, String> column = new TableColumn<>();
        column.textProperty().bind(strings.bind(key));
        column.setPrefWidth(width);
        column.setSortable(false);
        column.setCellValueFactory(data -> new ReadOnlyStringWrapper(value.apply(data.getValue())));
        return column;
    }

    private TableColumn<DemoOrder, String> statusColumn() {
        TableColumn<DemoOrder, String> column = new TableColumn<>();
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
                DemoStatus status = DemoStatus.valueOf(value);
                String style = "status-" + status.name().toLowerCase(Locale.ROOT);
                chip.setText(strings.text("status." + status.name().toLowerCase(Locale.ROOT)));
                chip.setAccessibleText(chip.getText());
                chip.getStyleClass().setAll("status-chip", style);
                setGraphic(chip);
                setText(null);
            }
        });
        return column;
    }

    private Node actionBar() {
        readyButton.textProperty().bind(strings.bind("orders.markReady"));
        readyButton.getStyleClass().addAll("button", "action-primary", "mark-ready");
        readyButton.setOnAction(event -> moveTo(DemoStatus.READY));

        completeButton.textProperty().bind(strings.bind("orders.complete"));
        completeButton.getStyleClass().addAll("button", "action-primary", "complete-order");
        completeButton.setOnAction(event -> askComplete());

        cancelButton.textProperty().bind(strings.bind("orders.cancel"));
        cancelButton.getStyleClass().addAll("button", "action-danger", "cancel-order");
        cancelButton.setOnAction(event -> askCancel());

        HBox actions = new HBox(8, readyButton, completeButton, cancelButton);
        actions.setAlignment(Pos.CENTER_LEFT);
        return actions;
    }

    // --- rendering ------------------------------------------------------------

    private void render() {
        List<DemoOrder> rows = visible();
        long active = demo.orders().stream().filter(order -> order.status().active()).count();
        context.setText(String.format(strings.text("orders.context"), active));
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

    private List<DemoOrder> visible() {
        String needle = search.getText() == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
        return demo.orders().stream()
                .filter(order -> order.status().active())
                .filter(order -> filter == null || order.status() == filter)
                .filter(order -> matches(order, needle))
                .sorted(Comparator.comparingInt(DemoOrder::token).reversed())
                .toList();
    }

    private static boolean matches(DemoOrder order, String needle) {
        if (needle.isEmpty()) {
            return true;
        }
        return order.tokenLabel().contains(needle)
                || Integer.toString(order.token()).equals(needle)
                || order.orderNo().toLowerCase(Locale.ROOT).contains(needle);
    }

    private Node placeholder() {
        boolean anyActive = demo.orders().stream().anyMatch(order -> order.status().active());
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
        DemoOrder order = selectedOrder();
        DemoStatus status = order == null ? null : order.status();
        readyButton.setDisable(status != DemoStatus.PENDING && status != DemoStatus.PREPARING);
        completeButton.setDisable(status != DemoStatus.READY);
        cancelButton.setDisable(order == null);
        reprintButton.setDisable(order == null);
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

    // --- printing -------------------------------------------------------------

    private void reprintSelected() {
        DemoOrder order = selectedOrder();
        if (order == null) {
            return;
        }
        printWorker.submit(() -> {
            String key;
            try {
                printService.reprint(order.id());
                key = "orders.reprintDone";
            } catch (RuntimeException failure) {
                key = "orders.reprintFailed";
            }
            String message = strings.text(key);
            Platform.runLater(() -> notifyUser(message));
        });
    }

    private DemoOrder selectedOrder() {
        return table.getSelectionModel().getSelectedItem();
    }

    private static String itemsSummary(DemoOrder order) {
        return order.lines().stream()
                .map(line -> line.quantity() + "\u00D7 " + line.name())
                .collect(Collectors.joining(", "));
    }

    // --- actions --------------------------------------------------------------

    private void askComplete() {
        DemoOrder order = selectedOrder();
        if (order == null) {
            return;
        }
        if (order.payment() == DemoPayment.UNPAID && !confirmUnpaid()) {
            return;
        }
        moveTo(DemoStatus.COMPLETED);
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
        DemoOrder order = selectedOrder();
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

        javafx.application.Platform.runLater(reason::requestFocus);
        dialog.showAndWait().ifPresent(text -> moveTo(DemoStatus.CANCELLED));
    }

    private void moveTo(DemoStatus next) {
        DemoOrder order = selectedOrder();
        if (order == null) {
            return;
        }
        DemoStatus previous = order.status();
        try {
            demo.setStatus(order.id(), next);
            selectedId = next.active() ? order.id() : null;
            showNotice(order, next, previous);
        } catch (DemoException failure) {
            Alert alert = Dialogs.alert(Alert.AlertType.ERROR, owner(),
                    strings.text("orders.error.title"), strings.text(switch (failure.reason()) {
                        case NOT_ALLOWED -> "orders.error.notAllowed";
                        case NOT_FOUND -> "orders.error.notFound";
                        case EMPTY_CART -> "orders.error.generic";
                    }));
            if (failure.reason() == DemoException.Reason.NOT_ALLOWED) {
                alert.setContentText(String.format(strings.text("orders.error.currentStatus"),
                        strings.text("status." + order.status().name().toLowerCase(Locale.ROOT))));
            }
            alert.showAndWait();
        }
        render();
    }

    /** A local confirmation with Undo when the order rules allow the step back. */
    private void showNotice(DemoOrder order, DemoStatus next, DemoStatus previous) {
        String key = switch (next) {
            case READY -> "orders.notice.ready";
            case PREPARING -> "orders.notice.preparing";
            case COMPLETED -> "orders.notice.completed";
            case CANCELLED -> "orders.notice.cancelled";
            case PENDING -> "orders.notice.pending";
        };
        noticeText.setText(String.format(strings.text(key), order.tokenLabel()));

        boolean canUndo = next.canMoveTo(previous);
        undoButton.setVisible(canUndo);
        undoButton.setManaged(canUndo);
        undoButton.setOnAction(event -> {
            try {
                demo.setStatus(order.id(), previous);
                selectedId = order.id();
            } catch (DemoException ignored) {
                // The rules changed under us; the next render shows the real status.
            }
            hideNotice();
            render();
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

    /** A short confirmation with no Undo, used by the reprint action. */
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
