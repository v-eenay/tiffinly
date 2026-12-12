package com.progyan.tiffinly.ui.screen;

import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderException;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.PaymentStatus;
import com.progyan.tiffinly.ui.OrderStatusUpdates;
import com.progyan.tiffinly.ui.component.EmptyState;
import com.progyan.tiffinly.ui.component.OrderPrompts;
import com.progyan.tiffinly.ui.component.Skeleton;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.icons.Icon;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/**
 * Kitchen: large cards for every active order, with a count for each state and only the
 * moves that state allows.
 *
 * <p>Waiting cards start or skip to ready. Preparing cards go ready or back to waiting.
 * Ready cards are completed or sent back to preparing. Cancel is available in all
 * three states and needs a reason. Completing an unpaid order needs an explicit
 * confirmation, recorded in the audit log.
 *
 * <p>Every card action is one guarded status change through {@link OrderService}, run
 * off the FX thread; the list is read again afterwards, so a stale card can never move
 * an order the wrong way. A rejected change shows a short reason and the card takes its
 * real state.
 */
public final class KitchenView extends BorderPane implements ShownView {

    private static final double GRID_GAP = 14;
    private static final double MIN_TILE_WIDTH = 250;
    private static final int MAX_COLUMNS = 6;

    /** From this board width the cards grow, so a 1920 screen has no dead zone. */
    private static final double WIDE_BOARD = 1600;

    /** A wide card keeps a readable shape: its height is about a third of its width. */
    private static final double WIDE_CARD_RATIO = 0.32;

    private static final double MIN_TILE_HEIGHT = 220;

    /** The filter row: the whole board first, then one state at a time. */
    private enum Filter {
        ALL("kitchen.filter.all", null),
        WAITING("kitchen.filter.waiting", OrderStatus.PENDING),
        PREPARING("kitchen.filter.preparing", OrderStatus.PREPARING),
        READY("kitchen.filter.ready", OrderStatus.READY);

        private final String key;
        private final OrderStatus status;

        Filter(String key, OrderStatus status) {
            this.key = key;
            this.status = status;
        }
    }

    private final Strings strings;
    private final OrderService orders;
    private final OrderPrompts prompts;
    private final AtomicBoolean refreshQueued = new AtomicBoolean();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "kitchen-screen");
        thread.setDaemon(true);
        return thread;
    });

    private final TilePane grid = new TilePane();
    private final Label context = new Label();
    private final Label error = new Label();
    private final Button retry = new Button();
    private final Skeleton skeleton = Skeleton.cards(3);
    private final ToggleGroup filterGroup = new ToggleGroup();
    private final Map<Filter, ToggleButton> filterButtons = new EnumMap<>(Filter.class);

    private Filter filter = Filter.ALL;
    private List<Order> loaded = List.of();
    private List<Order> visible = List.of();
    private boolean loading = true;
    private double boardWidth;
    private double boardHeight;
    private final BooleanProperty busy = new SimpleBooleanProperty(false);

    public KitchenView(Strings strings, OrderService orders, OrderStatusUpdates statusUpdates) {
        this(strings, orders, OrderPrompts.standard(), statusUpdates);
    }

    KitchenView(Strings strings, OrderService orders, OrderPrompts prompts,
                OrderStatusUpdates statusUpdates) {
        this.strings = strings;
        this.orders = orders;
        this.prompts = prompts;

        getStyleClass().add("kitchen");
        setTop(header());
        setCenter(scroll());

        strings.localeProperty().addListener((observable, previous, current) -> render());
        // A change made on Orders must not leave an old card here. Reads are coalesced,
        // and a kitchen that is not on screen reads again when it is shown.
        statusUpdates.addListener(() -> {
            if (!refreshQueued.compareAndSet(false, true)) {
                return;
            }
            Platform.runLater(() -> {
                refreshQueued.set(false);
                if (getScene() != null) {
                    refresh();
                }
            });
        });
        // Name the filters before the first read returns, so the row is never blank.
        render();
        refresh();
    }

    @Override
    public void onShown() {
        refresh();
    }

    /** Reads the active orders again; the shell calls this when the screen is shown. */
    public void refresh() {
        worker.submit(() -> {
            try {
                List<Order> active = orders.activeOrders().stream()
                        .filter(order -> order.status() == OrderStatus.PENDING
                                || order.status() == OrderStatus.PREPARING
                                || order.status() == OrderStatus.READY)
                        .sorted(Comparator
                                .comparingInt((Order order) -> rank(order.status()))
                                .thenComparingInt(Order::tokenNo))
                        .toList();
                Platform.runLater(() -> {
                    loaded = active;
                    loading = false;
                    clearError();
                    render();
                });
            } catch (RuntimeException failure) {
                Platform.runLater(() -> {
                    loading = false;
                    showError("orders.error.load");
                    render();
                });
            }
        });
    }

    /** Waiting first, then preparing, then ready: old work leaves the kitchen first. */
    private static int rank(OrderStatus status) {
        return switch (status) {
            case PENDING -> 0;
            case PREPARING -> 1;
            default -> 2;
        };
    }

    private Node header() {
        Label title = new Label();
        title.textProperty().bind(strings.bind("nav.kitchen"));
        title.getStyleClass().add("view-title");

        context.getStyleClass().add("view-subtitle");
        VBox heading = new VBox(2, title, context);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        retry.textProperty().bind(strings.bind("common.retry"));
        retry.getStyleClass().addAll("button", "kitchen-retry");
        retry.setVisible(false);
        retry.setManaged(false);
        retry.setOnAction(event -> refresh());

        HBox header = new HBox(10, heading, spacer, retry);
        header.getStyleClass().add("view-header");
        header.setAlignment(Pos.CENTER_LEFT);

        FlowPane filters = new FlowPane(8, 8);
        filters.getStyleClass().add("kitchen-filters");
        for (Filter candidate : Filter.values()) {
            ToggleButton button = new ToggleButton();
            button.getStyleClass().add("filter-button");
            button.setUserData(candidate);
            button.setToggleGroup(filterGroup);
            button.setAccessibleText(strings.text(candidate.key));
            filterButtons.put(candidate, button);
            filters.getChildren().add(button);
        }
        filterGroup.selectToggle(filterButtons.get(Filter.ALL));
        filterGroup.selectedToggleProperty().addListener((observable, previous, selected) -> {
            if (selected == null) {
                filterGroup.selectToggle(previous);
                return;
            }
            filter = (Filter) selected.getUserData();
            render();
        });

        error.getStyleClass().add("error-text");
        error.setWrapText(true);
        error.setVisible(false);
        error.setManaged(false);

        return new VBox(6, header, filters, error);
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
        scroll.viewportBoundsProperty().addListener((observable, previous, bounds) -> {
            boardWidth = bounds.getWidth();
            boardHeight = bounds.getHeight();
            sizeTiles();
        });
        return scroll;
    }

    /**
     * Fill the board with readable cards. The column count follows the card count, so
     * two cards share the row instead of crowding the left edge, and the rows stay
     * even, so the last row never holds one lonely card. On a wide board the cards also
     * grow down, and their actions sit at the bottom edge.
     */
    private void sizeTiles() {
        if (boardWidth <= 0 || visible.isEmpty()) {
            return;
        }
        int fits = (int) Math.floor((boardWidth + GRID_GAP) / (MIN_TILE_WIDTH + GRID_GAP));
        fits = Math.max(1, Math.min(MAX_COLUMNS, fits));
        int columns = Math.min(fits, visible.size());
        int rows = (int) Math.ceil((double) visible.size() / columns);
        columns = (int) Math.ceil((double) visible.size() / rows);
        double tileWidth = Math.floor((boardWidth - GRID_GAP * (columns - 1)) / columns) - 0.5;
        grid.setPrefColumns(columns);
        grid.setPrefTileWidth(tileWidth);
        grid.setPrefTileHeight(TilePane.USE_COMPUTED_SIZE);
        if (boardWidth < WIDE_BOARD || boardHeight <= 0) {
            return;
        }
        // A wide card takes more depth, but never less than its own content needs.
        double content = grid.getChildren().stream()
                .mapToDouble(node -> ((Region) node).prefHeight(tileWidth))
                .max()
                .orElse(0);
        double perRow = (boardHeight - GRID_GAP * (rows - 1)) / rows;
        grid.setPrefTileHeight(Math.max(content,
                Math.max(MIN_TILE_HEIGHT, Math.min(perRow, tileWidth * WIDE_CARD_RATIO))));
    }

    private void render() {
        context.setText(String.format(strings.text("kitchen.context"), loaded.size()));
        updateFilterCounts();

        if (loading) {
            grid.setPrefColumns(3);
            grid.setPrefTileHeight(TilePane.USE_COMPUTED_SIZE);
            grid.getChildren().setAll(skeleton);
            return;
        }
        if (loaded.isEmpty() && error.isVisible()) {
            grid.setPrefTileHeight(TilePane.USE_COMPUTED_SIZE);
            grid.getChildren().setAll(new EmptyState(strings, Icon.CHEF_HAT,
                    "kitchen.load.failedTitle", "orders.error.load"));
            return;
        }
        if (loaded.isEmpty()) {
            grid.setPrefTileHeight(TilePane.USE_COMPUTED_SIZE);
            grid.getChildren().setAll(new EmptyState(strings, Icon.CHEF_HAT,
                    "kitchen.emptyTitle", "kitchen.empty"));
            return;
        }

        visible = loaded.stream()
                .filter(order -> filter.status == null || order.status() == filter.status)
                .toList();
        if (visible.isEmpty()) {
            grid.setPrefTileHeight(TilePane.USE_COMPUTED_SIZE);
            grid.getChildren().setAll(new EmptyState(strings, Icon.CHEF_HAT,
                    "kitchen.emptyFilterTitle", "kitchen.emptyFilter"));
            return;
        }
        grid.getChildren().setAll(visible.stream().map(this::card).toList());
        sizeTiles();
    }

    /** Each filter shows the label and how many orders it would show. */
    private void updateFilterCounts() {
        for (Filter candidate : Filter.values()) {
            int count = candidate.status == null
                    ? loaded.size()
                    : (int) loaded.stream()
                            .filter(order -> order.status() == candidate.status)
                            .count();
            ToggleButton button = filterButtons.get(candidate);
            button.setText("%s %d".formatted(strings.text(candidate.key), count));
            button.setAccessibleText(button.getText());
        }
    }

    private Node card(Order order) {
        Label token = new Label(tokenLabel(order));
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
            Label row = new Label(line.quantity() + "\u00D7 " + line.itemName());
            row.getStyleClass().add("kitchen-line");
            row.setWrapText(true);
            row.setMaxWidth(Double.MAX_VALUE);
            lines.getChildren().add(row);
        }

        VBox actions = new VBox(6);
        switch (order.status()) {
            case PENDING -> {
                actions.getChildren().add(action("kitchen.startPreparing", "kitchen-action",
                        () -> move(order, OrderStatus.PREPARING, null, false)));
                actions.getChildren().add(action("kitchen.ready", "kitchen-secondary",
                        () -> move(order, OrderStatus.READY, null, false)));
            }
            case PREPARING -> {
                actions.getChildren().add(action("kitchen.ready", "kitchen-action",
                        () -> move(order, OrderStatus.READY, null, false)));
                actions.getChildren().add(action("kitchen.backToWaiting", "kitchen-secondary",
                        () -> move(order, OrderStatus.PENDING, null, false)));
            }
            case READY -> {
                actions.getChildren().add(action("kitchen.complete", "kitchen-action",
                        () -> complete(order)));
                actions.getChildren().add(action("kitchen.backToPreparing", "kitchen-secondary",
                        () -> move(order, OrderStatus.PREPARING, null, false)));
            }
            default -> {
                // Completed and cancelled orders never reach this screen.
            }
        }
        Button cancel = action("kitchen.cancel", "kitchen-secondary", () -> cancel(order));
        cancel.getStyleClass().add("action-danger");
        actions.getChildren().add(cancel);

        // On a tall wide card the actions stay at the bottom, next to the thumb.
        Region gap = new Region();
        VBox.setVgrow(gap, Priority.ALWAYS);

        VBox card = new VBox(10, top, orderNo, lines, gap, actions);
        card.getStyleClass().add("kitchen-card");
        return card;
    }

    private Button action(String key, String styleClass, Runnable action) {
        Button button = new Button();
        button.textProperty().bind(strings.bind(key));
        button.getStyleClass().addAll("button", styleClass);
        button.setMaxWidth(Double.MAX_VALUE);
        button.disableProperty().bind(busy);
        button.setOnAction(event -> action.run());
        return button;
    }

    /** Complete asks first when the order is unpaid; the answer is audited. */
    private void complete(Order order) {
        boolean unpaid = order.paymentStatus() == PaymentStatus.UNPAID;
        if (unpaid && !prompts.confirmUnpaid(owner(), strings)) {
            return;
        }
        move(order, OrderStatus.COMPLETED, null, unpaid);
    }

    /** Cancel needs a reason; an empty answer leaves the order untouched. */
    private void cancel(Order order) {
        prompts.cancelReason(owner(), strings)
                .ifPresent(reason -> move(order, OrderStatus.CANCELLED, reason, false));
    }

    /** One guarded change against the state the card shows, then a fresh read. */
    private void move(Order order, OrderStatus next, String reason, boolean unpaidConfirmed) {
        if (busy.get()) {
            return;
        }
        busy.set(true);
        worker.submit(() -> {
            try {
                orders.changeStatus(order.id(), order.status(), next, reason, unpaidConfirmed);
                Platform.runLater(() -> {
                    busy.set(false);
                    refresh();
                });
            } catch (OrderException rejected) {
                String key = switch (rejected.reason()) {
                    case STALE_STATUS -> "orders.error.status";
                    case NOT_FOUND -> "orders.error.notFound";
                    case ILLEGAL_TRANSITION -> "orders.error.notAllowed";
                    case REASON_REQUIRED -> "orders.cancel.reasonRequired";
                    default -> "orders.error.generic";
                };
                Platform.runLater(() -> {
                    busy.set(false);
                    showError(key);
                    refresh();
                });
            } catch (RuntimeException failure) {
                Platform.runLater(() -> {
                    busy.set(false);
                    showError("orders.error.generic");
                    refresh();
                });
            }
        });
    }

    private void showError(String key) {
        error.setText(strings.text(key));
        error.setVisible(true);
        error.setManaged(true);
        retry.setVisible(true);
        retry.setManaged(true);
    }

    private void clearError() {
        error.setVisible(false);
        error.setManaged(false);
        retry.setVisible(false);
        retry.setManaged(false);
    }

    private Window owner() {
        return getScene() == null ? null : getScene().getWindow();
    }

    private static String tokenLabel(Order order) {
        return "%03d".formatted(order.tokenNo());
    }
}
