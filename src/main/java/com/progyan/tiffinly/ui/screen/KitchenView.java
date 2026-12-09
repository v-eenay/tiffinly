package com.progyan.tiffinly.ui.screen;

import com.progyan.tiffinly.ui.component.EmptyState;
import com.progyan.tiffinly.ui.demo.DemoOrder;
import com.progyan.tiffinly.ui.demo.DemoStatus;
import com.progyan.tiffinly.ui.demo.DemoStore;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.icons.Icon;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;

/**
 * Kitchen: large cards for the demo orders that are pending or being prepared, with
 * big Preparing and Ready actions.
 *
 * <p>It reads the same demo store as Orders; the store tells every screen when an
 * action elsewhere changes a card.
 */
public final class KitchenView extends BorderPane {

    private static final double GRID_GAP = 14;
    private static final double MIN_TILE_WIDTH = 250;
    private static final int MAX_COLUMNS = 6;

    private final Strings strings;
    private final DemoStore demo;
    private final TilePane grid = new TilePane();
    private final Label context = new Label();

    public KitchenView(Strings strings, DemoStore demo) {
        this.strings = strings;
        this.demo = demo;

        getStyleClass().add("kitchen");
        setTop(header());
        setCenter(scroll());

        demo.addListener(this::render);
        strings.localeProperty().addListener((observable, previous, current) -> render());
        render();
    }

    private Node header() {
        Label title = new Label();
        title.textProperty().bind(strings.bind("nav.kitchen"));
        title.getStyleClass().add("view-title");

        Label chip = new Label();
        chip.textProperty().bind(strings.bind("ui.demo"));
        chip.accessibleTextProperty().bind(chip.textProperty());
        chip.getStyleClass().add("chip");

        context.getStyleClass().add("view-subtitle");
        VBox heading = new VBox(2, title, context);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox header = new HBox(10, heading, chip, spacer);
        header.getStyleClass().add("view-header");
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private Node scroll() {
        grid.getStyleClass().add("kitchen-grid");
        grid.setPrefTileHeight(TilePane.USE_COMPUTED_SIZE);
        grid.setHgap(GRID_GAP);
        grid.setVgap(GRID_GAP);
        grid.setTileAlignment(Pos.TOP_LEFT);
        grid.setMaxWidth(Double.MAX_VALUE);

        ScrollPane scroll = new ScrollPane(grid);
        scroll.setMaxWidth(Double.MAX_VALUE);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.viewportBoundsProperty().addListener(
                (observable, previous, bounds) -> sizeTiles(bounds.getWidth()));
        return scroll;
    }

    /** Fill the row with as many readable cards as fit, and let the cards grow. */
    private void sizeTiles(double width) {
        if (width <= 0) {
            return;
        }
        int columns = (int) Math.floor((width + GRID_GAP) / (MIN_TILE_WIDTH + GRID_GAP));
        columns = Math.max(1, Math.min(MAX_COLUMNS, columns));
        double tileWidth = Math.floor((width - GRID_GAP * (columns - 1)) / columns) - 0.5;
        grid.setPrefColumns(columns);
        grid.setPrefTileWidth(tileWidth);
    }

    private void render() {
        List<DemoOrder> orders = demo.orders().stream()
                .filter(order -> order.status() == DemoStatus.PENDING
                        || order.status() == DemoStatus.PREPARING)
                .sorted(Comparator
                        .comparingInt((DemoOrder order) -> order.status() == DemoStatus.PENDING ? 0 : 1)
                        .thenComparingInt(DemoOrder::token))
                .toList();
        context.setText(String.format(strings.text("kitchen.context"), orders.size()));

        if (orders.isEmpty()) {
            grid.getChildren().setAll(new EmptyState(strings, Icon.CHEF_HAT,
                    "kitchen.emptyTitle", "kitchen.empty"));
            return;
        }
        grid.getChildren().setAll(orders.stream().map(this::card).toList());
    }

    private Node card(DemoOrder order) {
        Label token = new Label(order.tokenLabel());
        token.getStyleClass().addAll("kitchen-token", "mono");

        Label status = new Label(strings.text(
                "status." + order.status().name().toLowerCase(Locale.ROOT)));
        status.setAccessibleText(status.getText());
        status.getStyleClass().addAll(
                "status-chip", "status-" + order.status().name().toLowerCase(Locale.ROOT));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox top = new HBox(10, token, spacer, status);
        top.setAlignment(Pos.CENTER_LEFT);

        Label orderNo = new Label(order.orderNo());
        orderNo.getStyleClass().add("hint");

        VBox lines = new VBox(4);
        for (var line : order.lines()) {
            Label row = new Label(line.quantity() + "\u00D7 " + line.name());
            row.getStyleClass().add("kitchen-line");
            row.setWrapText(true);
            row.setMaxWidth(Double.MAX_VALUE);
            lines.getChildren().add(row);
        }

        Button preparing = new Button();
        preparing.textProperty().bind(strings.bind("kitchen.startPreparing"));
        preparing.getStyleClass().addAll("button", "kitchen-secondary");
        preparing.setMaxWidth(Double.MAX_VALUE);
        preparing.setOnAction(event -> moveTo(order.id(), DemoStatus.PREPARING));

        Button ready = new Button();
        ready.textProperty().bind(strings.bind("kitchen.ready"));
        ready.getStyleClass().addAll("button", "kitchen-action", "kitchen-ready");
        ready.setMaxWidth(Double.MAX_VALUE);
        ready.setOnAction(event -> moveTo(order.id(), DemoStatus.READY));

        VBox actions = new VBox(6, ready);
        if (order.status() == DemoStatus.PENDING) {
            actions.getChildren().addFirst(preparing);
        }

        VBox card = new VBox(10, top, orderNo, lines, actions);
        card.getStyleClass().add("kitchen-card");
        return card;
    }

    private void moveTo(String orderId, DemoStatus next) {
        try {
            demo.setStatus(orderId, next);
        } catch (RuntimeException failure) {
            // The store refuses transitions the rules do not allow; the next render
            // shows the order's real status on both screens.
        }
    }
}
