package com.progyan.tiffinly.ui.screen;

import com.progyan.tiffinly.ui.demo.DemoOrder;
import com.progyan.tiffinly.ui.demo.DemoPayment;
import com.progyan.tiffinly.ui.demo.DemoStatus;
import com.progyan.tiffinly.ui.demo.DemoStore;
import com.progyan.tiffinly.ui.i18n.Strings;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

/**
 * Reports on the demo orders: a date range, KPI tiles, a payment-method table
 * and a CSV export.
 *
 * <p>Figures are demo figures and follow the demonstration's simple rules: orders
 * are counted by their business date, cancelled orders are excluded, and amounts
 * are order totals rather than a payment ledger. The real accounting queries and
 * date-range policy belong to the reports step, which stays open in the wiki.
 */
public final class ReportsView extends BorderPane {

    private enum Range {
        TODAY,
        WEEK,
        MONTH,
        CUSTOM
    }

    private record PaymentRow(DemoPayment payment, int orders, long totalPaisa) {
    }

    private final Strings strings;
    private final DemoStore demo;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "reports-screen");
        thread.setDaemon(true);
        return thread;
    });

    private final ToggleGroup rangeGroup = new ToggleGroup();
    private final DatePicker fromPicker = new DatePicker();
    private final DatePicker toPicker = new DatePicker();
    private final TableView<PaymentRow> paymentTable = new TableView<>();
    private final Label ordersValue = new Label();
    private final Label itemsValue = new Label();
    private final Label salesValue = new Label();
    private final Label unpaidValue = new Label();
    private final Label emptyHint = new Label();
    private final Label status = new Label();

    private Range range = Range.TODAY;
    private LocalDate fromDate;
    private LocalDate toDate;
    private boolean updatingDates;

    public ReportsView(Strings strings, DemoStore demo) {
        this.strings = strings;
        this.demo = demo;

        LocalDate today = demo.today();
        fromDate = today;
        toDate = today;

        getStyleClass().add("reports");
        setTop(header());
        setCenter(body());
        setBottom(statusBar());
        setDates(today, today);

        demo.addListener(this::render);
        strings.localeProperty().addListener((observable, previous, current) -> {
            paymentTable.refresh();
            render();
        });
        render();
    }

    private Node header() {
        Label title = bound("nav.reports", "view-title");
        Label chip = bound("ui.demo", "chip");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button export = new Button();
        export.textProperty().bind(strings.bind("reports.export"));
        export.getStyleClass().add("button");
        export.setOnAction(event -> exportCsv());

        HBox header = new HBox(8, title, chip, spacer, export);
        header.getStyleClass().add("view-header");
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private Node body() {
        VBox body = new VBox(16, rangeBar(), kpiRow(), paymentSection());
        return body;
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
        toPicker.setPrefWidth(140);
        useIsoDates(fromPicker);
        useIsoDates(toPicker);
        fromPicker.valueProperty().addListener((observable, previous, current) -> customDate(current, true));
        toPicker.valueProperty().addListener((observable, previous, current) -> customDate(current, false));

        HBox custom = new HBox(8,
                bound("reports.from", "field-label"), fromPicker,
                bound("reports.to", "field-label"), toPicker);
        custom.setAlignment(Pos.CENTER_LEFT);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox bar = new HBox(8, presets, spacer, custom);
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
        button.setUserData(value);
        button.setToggleGroup(rangeGroup);
        if (value == Range.TODAY) {
            button.setSelected(true);
        }
        bar.getChildren().add(button);
    }

    private Node kpiRow() {
        ordersValue.getStyleClass().addAll("kpi-value", "mono");
        itemsValue.getStyleClass().addAll("kpi-value", "mono");
        salesValue.getStyleClass().addAll("kpi-value", "mono");
        unpaidValue.getStyleClass().addAll("kpi-value", "mono");

        HBox row = new HBox(16,
                kpiTile("reports.kpi.orders", ordersValue),
                kpiTile("reports.kpi.items", itemsValue),
                kpiTile("reports.kpi.sales", salesValue),
                kpiTile("reports.kpi.unpaid", unpaidValue));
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

    private Node paymentSection() {
        paymentTable.getStyleClass().add("payment-table");
        paymentTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        paymentTable.getColumns().setAll(List.of(
                methodColumn(),
                countColumn(),
                amountColumn()));

        emptyHint.textProperty().bind(strings.bind("reports.empty"));
        emptyHint.getStyleClass().add("hint");
        emptyHint.setWrapText(true);
        paymentTable.setPlaceholder(new Label());
        VBox.setVgrow(paymentTable, Priority.ALWAYS);

        VBox section = new VBox(8,
                bound("reports.payments", "section-title"), emptyHint, paymentTable);
        return section;
    }

    private TableColumn<PaymentRow, String> methodColumn() {
        TableColumn<PaymentRow, String> column = new TableColumn<>();
        column.textProperty().bind(strings.bind("reports.method"));
        column.setPrefWidth(220);
        column.setCellValueFactory(data -> new ReadOnlyStringWrapper(
                strings.text(data.getValue().payment().labelKey())));
        return column;
    }

    private TableColumn<PaymentRow, String> countColumn() {
        TableColumn<PaymentRow, String> column = new TableColumn<>();
        column.textProperty().bind(strings.bind("reports.ordersCount"));
        column.setPrefWidth(140);
        column.setCellValueFactory(data -> new ReadOnlyStringWrapper(
                Integer.toString(data.getValue().orders())));
        return column;
    }

    private TableColumn<PaymentRow, String> amountColumn() {
        TableColumn<PaymentRow, String> column = new TableColumn<>();
        column.textProperty().bind(strings.bind("reports.amount"));
        column.setPrefWidth(200);
        column.setStyle("-fx-font-family: 'IBM Plex Mono'; -fx-alignment: center-right;");
        column.setCellValueFactory(data -> new ReadOnlyStringWrapper(
                strings.money(data.getValue().totalPaisa())));
        return column;
    }

    private Node statusBar() {
        status.getStyleClass().add("hint");
        status.setWrapText(true);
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
        render();
    }

    private void selectRange(Range next) {
        range = next;
        LocalDate today = demo.today();
        switch (next) {
            case TODAY -> setDates(today, today);
            case WEEK -> setDates(today.minusDays(6), today);
            case MONTH -> setDates(today.withDayOfMonth(1), today);
            case CUSTOM -> {
                // The pickers already hold the custom range.
            }
        }
        render();
    }

    // --- rendering ------------------------------------------------------------

    private void render() {
        List<DemoOrder> rows = ordersInRange();
        long items = rows.stream()
                .flatMap(order -> order.lines().stream())
                .mapToLong(line -> line.quantity())
                .sum();
        long sales = rows.stream().mapToLong(DemoOrder::totalPaisa).sum();
        long unpaid = rows.stream().filter(order -> order.payment() == DemoPayment.UNPAID).count();

        ordersValue.setText(Integer.toString(rows.size()));
        itemsValue.setText(Long.toString(items));
        salesValue.setText(strings.money(sales));
        unpaidValue.setText(Long.toString(unpaid));
        paymentTable.setItems(FXCollections.observableArrayList(paymentRows(rows)));
        emptyHint.setVisible(rows.isEmpty());
        emptyHint.setManaged(rows.isEmpty());
    }

    private List<DemoOrder> ordersInRange() {
        LocalDate start = fromDate.isAfter(toDate) ? toDate : fromDate;
        LocalDate end = fromDate.isAfter(toDate) ? fromDate : toDate;
        return demo.orders().stream()
                .filter(order -> order.status() != DemoStatus.CANCELLED)
                .filter(order -> !order.businessDate().isBefore(start)
                        && !order.businessDate().isAfter(end))
                .sorted(Comparator.comparing(DemoOrder::businessDate).thenComparingInt(DemoOrder::token))
                .toList();
    }

    private static List<PaymentRow> paymentRows(List<DemoOrder> orders) {
        List<PaymentRow> rows = new ArrayList<>();
        for (DemoPayment payment : DemoPayment.values()) {
            List<DemoOrder> matching = orders.stream()
                    .filter(order -> order.payment() == payment)
                    .toList();
            rows.add(new PaymentRow(payment, matching.size(),
                    matching.stream().mapToLong(DemoOrder::totalPaisa).sum()));
        }
        return rows;
    }

    // --- CSV ------------------------------------------------------------------

    private void exportCsv() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(strings.text("reports.export"));
        chooser.setInitialFileName("tiffinly-report-%s_%s.csv".formatted(fromDate, toDate));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV", "*.csv"));
        var file = chooser.showSaveDialog(getScene() == null ? null : getScene().getWindow());
        if (file == null) {
            return;
        }
        String csv = csv(ordersInRange());
        worker.submit(() -> {
            try {
                Files.writeString(file.toPath(), csv, StandardCharsets.UTF_8);
                Platform.runLater(() -> showStatus("reports.exported", file.getAbsolutePath()));
            } catch (IOException failure) {
                Platform.runLater(() -> showError("reports.exportFailed"));
            }
        });
    }

    /** Demo export: one row per non-cancelled order, values kept faithful. */
    static String csv(List<DemoOrder> orders) {
        StringBuilder csv = new StringBuilder(
                "order_no,token,business_date,status,payment,items,total_paisa\n");
        for (DemoOrder order : orders) {
            String items = order.lines().stream()
                    .map(line -> line.quantity() + " x " + line.name())
                    .collect(Collectors.joining("; "));
            csv.append(String.join(",",
                            escape(order.orderNo()),
                            Integer.toString(order.token()),
                            order.businessDate().toString(),
                            order.status().name(),
                            order.payment().name(),
                            escape(items),
                            Long.toString(order.totalPaisa())))
                    .append('\n');
        }
        return csv.toString();
    }

    private static String escape(String value) {
        String text = value == null ? "" : value;
        if (text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }

    // --- helpers --------------------------------------------------------------

    private void showStatus(String key, String path) {
        status.getStyleClass().setAll("hint");
        status.setText(String.format(strings.text(key), path));
    }

    private void showError(String key) {
        status.getStyleClass().setAll("error-text");
        status.setText(strings.text(key));
    }

    private Label bound(String key, String styleClass) {
        Label label = new Label();
        label.textProperty().bind(strings.bind(key));
        label.getStyleClass().add(styleClass);
        return label;
    }
}
