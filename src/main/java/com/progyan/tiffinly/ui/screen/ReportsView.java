package com.progyan.tiffinly.ui.screen;

import com.progyan.tiffinly.orders.PaymentStatus;
import com.progyan.tiffinly.payments.PaymentMethod;
import com.progyan.tiffinly.reports.ReportCsv;
import com.progyan.tiffinly.reports.ReportService;
import com.progyan.tiffinly.reports.SalesReport;
import com.progyan.tiffinly.ui.component.EmptyState;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.icons.Icon;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

/**
 * Read-only sales reports from {@link ReportService}: a business-date range, money
 * KPI tiles, orders by status, the payment ledger by method, item sales, and the
 * cancelled and refunded lists. One CSV holds every section.
 *
 * <p>Each range is read on a worker thread; a newer request discards an older answer.
 * The screen shows a loading line, a short error line or the chosen empty state instead
 * of stale figures.
 */
public final class ReportsView extends BorderPane implements ShownView {

    private enum Range {
        TODAY,
        WEEK,
        MONTH,
        CUSTOM
    }

    private final Strings strings;
    private final ReportService reports;
    private final Supplier<LocalDate> today;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "reports-screen");
        thread.setDaemon(true);
        return thread;
    });

    private final ToggleGroup rangeGroup = new ToggleGroup();
    private final DatePicker fromPicker = new DatePicker();
    private final DatePicker toPicker = new DatePicker();
    private final Label period = new Label();
    private final Label grossValue = new Label();
    private final Label refundsValue = new Label();
    private final Label netValue = new Label();
    private final Label ordersValue = new Label();
    private final Label itemsTotal = new Label();
    private final Button exportButton = new Button();
    private final HBox statusStrip = new HBox(8);
    private final TableView<SalesReport.MethodTotal> paymentTable = new TableView<>();
    private final TableView<SalesReport.ItemTotal> itemsTable = new TableView<>();
    private final TableView<SalesReport.CancelledOrder> cancelledTable = new TableView<>();
    private final TableView<SalesReport.RefundLine> refundsTable = new TableView<>();
    private final VBox paymentSection = new VBox(8);
    private final VBox itemsSection = new VBox(8);
    private final VBox cancelledSection = new VBox(8);
    private final VBox refundsSection = new VBox(8);
    private final EmptyState emptyState;
    private final Label status = new Label();

    private Range range = Range.TODAY;
    private LocalDate fromDate;
    private LocalDate toDate;
    private boolean updatingDates;
    private long request;
    private SalesReport current;

    public ReportsView(Strings strings, ReportService reports, Supplier<LocalDate> today) {
        this.strings = strings;
        this.reports = reports;
        this.today = today;

        LocalDate date = today.get();
        fromDate = date;
        toDate = date;
        emptyState = new EmptyState(strings, Icon.CHART_COLUMN,
                "reports.emptyTitle", "reports.empty");

        getStyleClass().add("reports");
        setTop(header());
        setCenter(body());
        setBottom(statusBar());
        setDates(date, date);
        renderPeriod();

        strings.localeProperty().addListener((observable, previous, next) -> {
            renderPeriod();
            paymentTable.refresh();
            itemsTable.refresh();
            cancelledTable.refresh();
            refundsTable.refresh();
            if (current != null) {
                render(current);
            }
        });
        refresh();
    }

    private Node header() {
        Label title = bound("nav.reports", "view-title");
        period.getStyleClass().add("hint");
        period.setMinWidth(Region.USE_PREF_SIZE);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        exportButton.textProperty().bind(strings.bind("reports.export"));
        exportButton.getStyleClass().add("button");
        exportButton.setDisable(true);
        exportButton.setOnAction(event -> exportCsv());

        HBox header = new HBox(8, title, period, spacer, exportButton);
        header.getStyleClass().add("view-header");
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private Node body() {
        buildPaymentSection();
        buildItemsSection();
        buildCancelledSection();
        buildRefundsSection();

        VBox content = new VBox(16, rangeBar(), kpiRow(), statusStrip, emptyState,
                paymentSection, itemsSection, cancelledSection, refundsSection);
        content.setMaxWidth(1400);
        content.setAlignment(Pos.TOP_LEFT);

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        return scroll;
    }

    private Node rangeBar() {
        HBox presets = new HBox(8);
        presets.getStyleClass().add("filter-bar");
        preset(presets, "reports.range.today", Range.TODAY);
        preset(presets, "reports.range.week", Range.WEEK);
        preset(presets, "reports.range.month", Range.MONTH);
        preset(presets, "reports.range.custom", Range.CUSTOM);
        rangeGroup.selectedToggleProperty().addListener((observable, previous, selected) -> {
            if (selected == null) {
                rangeGroup.selectToggle(previous);
            } else {
                selectRange((Range) selected.getUserData());
            }
        });

        fromPicker.setPrefWidth(140);
        fromPicker.setMinWidth(120);
        fromPicker.setMaxWidth(140);
        toPicker.setPrefWidth(140);
        toPicker.setMinWidth(120);
        toPicker.setMaxWidth(140);
        useIsoDates(fromPicker);
        useIsoDates(toPicker);
        fromPicker.valueProperty().addListener(
                (observable, previous, next) -> customDate(next, true));
        toPicker.valueProperty().addListener(
                (observable, previous, next) -> customDate(next, false));

        Label fromLabel = bound("reports.from", "field-label");
        Label toLabel = bound("reports.to", "field-label");
        fromLabel.setMinWidth(Region.USE_PREF_SIZE);
        toLabel.setMinWidth(Region.USE_PREF_SIZE);
        fromLabel.setLabelFor(fromPicker);
        toLabel.setLabelFor(toPicker);
        fromPicker.accessibleTextProperty().bind(strings.bind("reports.from"));
        toPicker.accessibleTextProperty().bind(strings.bind("reports.to"));
        HBox custom = new HBox(8, fromLabel, fromPicker, toLabel, toPicker);
        custom.setAlignment(Pos.CENTER_LEFT);

        FlowPane bar = new FlowPane(8, 8, presets, custom);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("reports-toolbar");
        return bar;
    }

    /** A business date reads as 2026-12-08 here, never in a locale's month-first order. */
    private static void useIsoDates(DatePicker picker) {
        picker.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(LocalDate date) {
                return date == null ? "" : date.toString();
            }

            @Override
            public LocalDate fromString(String text) {
                if (text == null || text.isBlank()) {
                    return null;
                }
                try {
                    return LocalDate.parse(text.trim());
                } catch (java.time.format.DateTimeParseException invalid) {
                    return null;
                }
            }
        });
    }

    private void preset(HBox bar, String key, Range value) {
        ToggleButton button = new ToggleButton();
        button.textProperty().bind(strings.bind(key));
        button.getStyleClass().add("filter-button");
        button.setMinWidth(Region.USE_PREF_SIZE);
        button.setUserData(value);
        button.setToggleGroup(rangeGroup);
        if (value == Range.TODAY) {
            button.setSelected(true);
        }
        bar.getChildren().add(button);
    }

    private Node kpiRow() {
        for (Label value : List.of(grossValue, refundsValue, netValue, ordersValue)) {
            value.getStyleClass().addAll("kpi-value", "mono");
        }
        HBox row = new HBox(16,
                kpiTile("reports.kpi.gross", grossValue),
                kpiTile("reports.kpi.refunds", refundsValue),
                kpiTile("reports.kpi.net", netValue),
                kpiTile("reports.kpi.orders", ordersValue));
        row.getStyleClass().add("reports-kpis");
        return row;
    }

    private Node kpiTile(String labelKey, Label value) {
        VBox tile = new VBox(4, bound(labelKey, "kpi-label"), value);
        tile.getStyleClass().add("kpi-tile");
        HBox.setHgrow(tile, Priority.ALWAYS);
        tile.setMaxWidth(Double.MAX_VALUE);
        return tile;
    }

    private void buildPaymentSection() {
        paymentTable.getStyleClass().add("payment-table");
        paymentTable.getColumns().setAll(List.of(
                textColumn("reports.method", 200,
                        row -> strings.text(methodKey(row.method())), true),
                textColumn("reports.payments", 110,
                        row -> Integer.toString(row.payments()), false),
                moneyColumn("reports.gross", row -> row.grossPaisa()),
                moneyColumn("reports.refunds", row -> row.refundsPaisa()),
                moneyColumn("reports.net", row -> row.netPaisa())));
        configure(paymentTable);
        paymentSection.getChildren().setAll(
                bound("reports.paymentsTitle", "section-title"), paymentTable);
    }

    private void buildItemsSection() {
        itemsTable.getStyleClass().add("items-table");
        itemsTable.getColumns().setAll(List.of(
                textColumn("reports.item", 320, SalesReport.ItemTotal::name, true),
                textColumn("reports.quantity", 120,
                        row -> Long.toString(row.quantity()), false),
                moneyColumn("reports.total", SalesReport.ItemTotal::totalPaisa)));
        configure(itemsTable);
        itemsTotal.getStyleClass().addAll("hint", "mono");
        itemsTotal.setMinWidth(Region.USE_PREF_SIZE);
        HBox heading = new HBox(8, bound("reports.items", "section-title"), itemsTotal);
        heading.setAlignment(Pos.CENTER_LEFT);
        itemsSection.getChildren().setAll(heading, itemsTable);
    }

    private void buildCancelledSection() {
        cancelledTable.getStyleClass().add("cancelled-table");
        cancelledTable.getColumns().setAll(List.of(
                textColumn("reports.token", 100,
                        row -> Integer.toString(row.tokenNo()), false),
                textColumn("reports.orderNo", 200,
                        SalesReport.CancelledOrder::orderNo, true),
                moneyColumn("reports.total", SalesReport.CancelledOrder::totalPaisa),
                textColumn("reports.paymentStatus", 130,
                        row -> strings.text(paymentKey(row.paymentStatus())), false),
                textColumn("reports.reason", 300,
                        row -> row.reason() == null ? "" : row.reason(), true)));
        configure(cancelledTable);
        cancelledSection.getChildren().setAll(
                bound("reports.cancelled", "section-title"), cancelledTable);
    }

    private void buildRefundsSection() {
        refundsTable.getStyleClass().add("refunds-table");
        refundsTable.getColumns().setAll(List.of(
                textColumn("reports.orderNo", 200,
                        SalesReport.RefundLine::orderNo, true),
                textColumn("reports.method", 140,
                        row -> strings.text(methodKey(row.method())), false),
                moneyColumn("reports.amount", SalesReport.RefundLine::amountPaisa),
                textColumn("reports.reason", 320,
                        row -> row.reason() == null ? "" : row.reason(), true)));
        configure(refundsTable);
        refundsSection.getChildren().setAll(
                bound("reports.refundsTitle", "section-title"), refundsTable);
    }

    private void configure(TableView<?> table) {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.setPlaceholder(new Label());
        table.setFixedCellSize(40);
        table.setMinHeight(Region.USE_PREF_SIZE);
        table.setMaxHeight(Region.USE_PREF_SIZE);
        table.setMaxWidth(Double.MAX_VALUE);
    }

    private <T> TableColumn<T, String> textColumn(
            String key, double width, java.util.function.Function<T, String> value,
            boolean wrap) {
        TableColumn<T, String> column = new TableColumn<>();
        column.textProperty().bind(strings.bind(key));
        column.setPrefWidth(width);
        column.setSortable(false);
        column.setCellValueFactory(data -> new ReadOnlyStringWrapper(value.apply(data.getValue())));
        if (wrap) {
            column.setCellFactory(ignored -> new javafx.scene.control.TableCell<>() {
                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    setText(empty ? null : item);
                    setWrapText(true);
                }
            });
        }
        return column;
    }

    private <T> TableColumn<T, String> moneyColumn(
            String key, java.util.function.ToLongFunction<T> value) {
        TableColumn<T, String> column = new TableColumn<>();
        column.textProperty().bind(strings.bind(key));
        column.setPrefWidth(160);
        column.setSortable(false);
        column.setStyle("-fx-font-family: 'IBM Plex Mono'; -fx-alignment: center-right;");
        column.setCellValueFactory(data -> new ReadOnlyStringWrapper(
                strings.money(value.applyAsLong(data.getValue()))));
        return column;
    }

    private Node statusBar() {
        status.getStyleClass().add("hint");
        status.setWrapText(true);
        status.accessibleTextProperty().bind(status.textProperty());
        HBox bar = new HBox(status);
        bar.getStyleClass().add("reports-status");
        return bar;
    }

    // --- range ----------------------------------------------------------------

    private void setDates(LocalDate start, LocalDate end) {
        updatingDates = true;
        fromDate = start;
        toDate = end;
        fromPicker.setValue(start);
        toPicker.setValue(end);
        updatingDates = false;
    }

    private void customDate(LocalDate value, boolean isFrom) {
        if (updatingDates || value == null) {
            return;
        }
        if (isFrom) {
            fromDate = value;
        } else {
            toDate = value;
        }
        if (range != Range.CUSTOM) {
            range = Range.CUSTOM;
            rangeGroup.selectToggle(rangeGroup.getToggles().get(3));
        }
        renderPeriod();
        refresh();
    }

    private void selectRange(Range next) {
        range = next;
        LocalDate date = today.get();
        switch (next) {
            case TODAY -> setDates(date, date);
            case WEEK -> setDates(date.minusDays(6), date);
            case MONTH -> setDates(date.withDayOfMonth(1), date);
            case CUSTOM -> {
                // The pickers already hold the custom range.
            }
        }
        renderPeriod();
        refresh();
    }

    private LocalDate start() {
        return fromDate.isAfter(toDate) ? toDate : fromDate;
    }

    private LocalDate end() {
        return fromDate.isAfter(toDate) ? fromDate : toDate;
    }

    private void renderPeriod() {
        period.setText(String.format(strings.text("reports.period"), start(), end()));
    }

    // --- loading --------------------------------------------------------------

    /** The shell calls this when the screen is shown; the figures update in place. */
    @Override
    public void onShown() {
        refreshQuietly();
    }

    /** A background read that keeps the shown figures until the new ones arrive. */
    private void refreshQuietly() {
        long id = ++request;
        LocalDate from = start();
        LocalDate to = end();
        worker.submit(() -> {
            try {
                SalesReport loaded = reports.report(from, to);
                Platform.runLater(() -> {
                    if (id == request) {
                        render(loaded);
                    }
                });
            } catch (RuntimeException failure) {
                Platform.runLater(() -> {
                    if (id == request) {
                        showError();
                    }
                });
            }
        });
    }

    /** No stale figure stays on screen while a new range is read. */
    private void refresh() {
        long id = ++request;
        clearView();
        status.getStyleClass().setAll("hint");
        status.setText(strings.text("reports.loading"));
        LocalDate from = start();
        LocalDate to = end();
        worker.submit(() -> {
            try {
                SalesReport loaded = reports.report(from, to);
                Platform.runLater(() -> {
                    if (id == request) {
                        render(loaded);
                    }
                });
            } catch (RuntimeException failure) {
                Platform.runLater(() -> {
                    if (id == request) {
                        showError();
                    }
                });
            }
        });
    }

    private void clearView() {
        for (Label value : List.of(grossValue, refundsValue, netValue, ordersValue)) {
            value.setText("");
        }
        statusStrip.getChildren().clear();
        itemsTotal.setText("");
        for (TableView<?> table : List.of(paymentTable, itemsTable, cancelledTable,
                refundsTable)) {
            table.getItems().clear();
        }
        for (Node section : List.of(paymentSection, itemsSection, cancelledSection,
                refundsSection, emptyState)) {
            show(section, false);
        }
        exportButton.setDisable(true);
    }

    private void render(SalesReport report) {
        current = report;
        status.getStyleClass().setAll("hint");
        status.setText("");
        exportButton.setDisable(false);

        grossValue.setText(strings.money(report.grossPaisa()));
        refundsValue.setText(strings.money(report.refundsPaisa()));
        netValue.setText(strings.money(report.netPaisa()));
        ordersValue.setText(Integer.toString(report.orderCount()));

        List<Node> chips = new ArrayList<>();
        for (SalesReport.StatusCount count : report.statusCounts()) {
            Label chip = new Label(strings.text(statusKey(count.status()))
                    + "  " + count.orders());
            chip.getStyleClass().add("report-count");
            chips.add(chip);
        }
        statusStrip.getChildren().setAll(chips);

        paymentTable.setItems(FXCollections.observableArrayList(report.methods()));
        paymentTable.setPrefHeight(tableHeight(report.methods().size()));

        itemsTable.setItems(FXCollections.observableArrayList(report.items()));
        itemsTable.setPrefHeight(tableHeight(report.items().size()));
        itemsTotal.setText(itemsTotal(report));

        cancelledTable.setItems(FXCollections.observableArrayList(report.cancelledOrders()));
        cancelledTable.setPrefHeight(tableHeight(report.cancelledOrders().size()));

        refundsTable.setItems(FXCollections.observableArrayList(report.refundLines()));
        refundsTable.setPrefHeight(tableHeight(report.refundLines().size()));

        boolean hasData = !report.empty();
        emptyState.setVisible(!hasData);
        emptyState.setManaged(!hasData);
        show(paymentSection, hasData);
        show(itemsSection, hasData && !report.items().isEmpty());
        show(cancelledSection, !report.cancelledOrders().isEmpty());
        show(refundsSection, !report.refundLines().isEmpty());
    }

    /** Header plus rows, and a scroll limit so a long list does not push the rest away. */
    private static double tableHeight(int rows) {
        int visible = Math.max(1, Math.min(rows, 8));
        return 36 + visible * 40 + 2;
    }

    private static void show(Node section, boolean visible) {
        section.setVisible(visible);
        section.setManaged(visible);
    }

    private void showError() {
        clearView();
        status.getStyleClass().setAll("error-text");
        status.setText(strings.text("reports.loadFailed"));
    }

    /** "\u00B7 7" after the section title: the units sold in the range. */
    private String itemsTotal(SalesReport report) {
        return "\u00B7 " + report.itemCount();
    }

    // --- CSV ------------------------------------------------------------------

    private void exportCsv() {
        SalesReport report = current;
        if (report == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle(strings.text("reports.export"));
        chooser.setInitialFileName(ReportCsv.fileName(report));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV", "*.csv"));
        var file = chooser.showSaveDialog(getScene() == null ? null : getScene().getWindow());
        if (file == null) {
            return;
        }
        String csv = ReportCsv.write(report);
        worker.submit(() -> {
            try {
                Files.writeString(file.toPath(), csv, StandardCharsets.UTF_8);
                Platform.runLater(() -> showStatus("reports.exported", file.getAbsolutePath()));
            } catch (IOException failure) {
                Platform.runLater(() -> {
                    status.getStyleClass().setAll("error-text");
                    status.setText(strings.text("reports.exportFailed"));
                });
            }
        });
    }

    // --- helpers --------------------------------------------------------------

    private static String methodKey(PaymentMethod method) {
        return "pay." + method.name().toLowerCase(Locale.ROOT);
    }

    private static String paymentKey(PaymentStatus status) {
        return "pay." + status.name().toLowerCase(Locale.ROOT);
    }

    private static String statusKey(com.progyan.tiffinly.orders.OrderStatus status) {
        return "status." + status.name().toLowerCase(Locale.ROOT);
    }

    private void showStatus(String key, String path) {
        status.getStyleClass().setAll("hint");
        status.setText(String.format(strings.text(key), path));
    }

    private Label bound(String key, String styleClass) {
        Label label = new Label();
        label.textProperty().bind(strings.bind(key));
        label.getStyleClass().add(styleClass);
        return label;
    }
}
