package com.progyan.tiffinly.ui.board;

import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.motion.Motion;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;

/**
 * The customer board: every active order token, in three state groups.
 *
 * <p>Full-screen on the monitor chosen in Settings when it exists; otherwise a
 * resizable window on the available screen, so the board never blocks the POS.
 * Tokens come from {@link CustomerBoardState}, which is filled from one database read
 * and then only from committed status events. Ready tokens are the biggest, because a
 * customer looks for their token there first. A token that becomes ready while the
 * board is open is highlighted for ten seconds. The limit is the display count from
 * Settings, applied to each group, so waiting work never pushes a ready token away.
 */
public final class BoardWindow {

    private static final long HIGHLIGHT_MILLIS = 10_000;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");

    private final Strings strings;
    private final OrderService orders;
    private final CustomerBoardState state;
    private final IntSupplier displayLimit;
    private final IntSupplier screenIndex;
    private final Supplier<String> branchName;

    private final Map<OrderStatus, FlowPane> tokenPanes = new EnumMap<>(OrderStatus.class);
    private final Map<OrderStatus, VBox> groupBoxes = new EnumMap<>(OrderStatus.class);
    private final Map<OrderStatus, Label> counts = new EnumMap<>(OrderStatus.class);
    private final Map<OrderStatus, Label> overflow = new EnumMap<>(OrderStatus.class);
    private final Map<String, Long> highlightUntil = new HashMap<>();
    private final Map<String, Label> shown = new HashMap<>();
    private final Set<String> previousReady = new HashSet<>();
    private final Timeline ticker;
    private final ExecutorService loader = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "board-loader");
        thread.setDaemon(true);
        return thread;
    });

    private Stage stage;
    private VBox root;
    private HBox lowerRow;
    private Label empty;
    private Label clock;
    private List<String> shownSignature = List.of();
    private boolean firstRender = true;
    /** True while the first database read of this visit is in flight. */
    private volatile boolean seeding;

    public BoardWindow(Strings strings, OrderService orders, CustomerBoardState state,
                       IntSupplier displayLimit, IntSupplier screenIndex,
                       Supplier<String> branchName) {
        this.strings = strings;
        this.orders = orders;
        this.state = state;
        this.displayLimit = displayLimit;
        this.screenIndex = screenIndex;
        this.branchName = branchName;

        ticker = new Timeline(new KeyFrame(Duration.seconds(1), event -> {
            updateClock();
            if (stage != null && stage.isShowing()) {
                render();
            }
        }));
        ticker.setCycleCount(Timeline.INDEFINITE);

        // Events arrive on the thread that committed the change; the board redraws on FX.
        state.addListener(() -> Platform.runLater(this::render));
        strings.localeProperty().addListener((observable, previous, current) -> {
            // Rebuild, so the counts and the overflow line take the new words.
            shownSignature = List.of();
            render();
        });
    }

    /** Open the board, or bring it back to the front when it is already showing. */
    public void show(Window owner) {
        if (stage == null) {
            build(owner);
        }
        refresh();
        render();
        if (!stage.isShowing()) {
            boolean fullScreen = place(owner);
            stage.show();
            if (fullScreen) {
                // Full screen after showing; setting it earlier can leave the stage
                // on the owner's monitor instead of the second screen.
                stage.setFullScreen(true);
            }
            ticker.play();
        } else {
            stage.toFront();
        }
    }

    public void hide() {
        if (stage != null) {
            stage.hide();
        }
    }

    /** Reads the active orders again; the board is rebuilt after a restart this way. */
    private void refresh() {
        seeding = true;
        loader.submit(() -> {
            // A snapshot read that races an event is dropped and read again.
            for (int attempt = 0; attempt < 3; attempt++) {
                long revision = state.revision();
                List<Order> active;
                try {
                    active = orders.activeOrders();
                } catch (RuntimeException failure) {
                    Platform.runLater(() -> seeding = false);
                    return;
                }
                if (state.seed(revision, active)) {
                    // The first fill is not a new token, so it gets no tint.
                    Platform.runLater(() -> {
                        seeding = false;
                        render();
                    });
                    return;
                }
            }
            Platform.runLater(() -> seeding = false);
        });
    }

    private void build(Window owner) {
        Label branch = new Label(branchName.get());
        branch.getStyleClass().add("board-branch");
        // A long business name must not push the clock or the title off screen.
        branch.setMaxWidth(480);
        branch.setMinWidth(0);

        Label title = new Label();
        title.textProperty().bind(strings.bind("board.title"));
        title.getStyleClass().add("board-title");
        title.setMinWidth(Region.USE_PREF_SIZE);

        clock = new Label();
        clock.getStyleClass().addAll("board-clock", "mono");
        clock.setMinWidth(Region.USE_PREF_SIZE);
        updateClock();

        HBox header = new HBox(16, branch, title, clock);
        header.setAlignment(Pos.CENTER);
        header.getStyleClass().add("board-header");

        VBox ready = group(OrderStatus.READY);
        VBox preparing = group(OrderStatus.PREPARING);
        VBox waiting = group(OrderStatus.PENDING);

        lowerRow = new HBox(26, preparing, waiting);
        lowerRow.getStyleClass().add("board-lower");
        HBox.setHgrow(preparing, Priority.ALWAYS);
        HBox.setHgrow(waiting, Priority.ALWAYS);
        preparing.setMaxWidth(Double.MAX_VALUE);
        waiting.setMaxWidth(Double.MAX_VALUE);

        empty = new Label();
        empty.textProperty().bind(strings.bind("board.empty"));
        empty.getStyleClass().add("board-empty");
        empty.setWrapText(true);
        empty.setVisible(false);
        empty.setManaged(false);

        Label collect = new Label();
        collect.textProperty().bind(strings.bind("board.collect"));
        collect.getStyleClass().add("board-collect");
        collect.setWrapText(true);

        HBox collectRow = new HBox(collect);
        collectRow.setAlignment(Pos.CENTER);

        // Keep the footer at the foot of the screen, whatever the token count.
        Region footerGap = new Region();
        VBox.setVgrow(footerGap, Priority.ALWAYS);

        root = new VBox(20, header, ready, lowerRow, empty, footerGap, collectRow);
        root.getStyleClass().add("board");
        root.setAlignment(Pos.TOP_LEFT);
        if ("ne".equals(strings.locale().getLanguage())) {
            root.getStyleClass().add("nepali");
        }
        strings.localeProperty().addListener((observable, previous, current) -> {
            root.getStyleClass().remove("nepali");
            if ("ne".equals(current.getLanguage())) {
                root.getStyleClass().add("nepali");
            }
        });

        Scene scene = new Scene(root, 1100, 680);
        var stylesheet = BoardWindow.class.getResource("/ui/app.css");
        if (stylesheet != null) {
            scene.getStylesheets().add(stylesheet.toExternalForm());
        }

        stage = new Stage();
        if (owner != null) {
            stage.initOwner(owner);
        }
        stage.setTitle(strings.text("board.title"));
        stage.setScene(scene);
        stage.setOnHidden(event -> ticker.stop());
    }

    /** One state group: its name, how many orders it holds, and its tokens. */
    private VBox group(OrderStatus status) {
        Label title = new Label();
        title.textProperty().bind(strings.bind(groupKey(status)));
        title.getStyleClass().add("board-group-title");

        Label count = new Label("0");
        count.getStyleClass().addAll("board-count", "mono");
        counts.put(status, count);

        HBox header = new HBox(10, title, count);
        header.setAlignment(Pos.CENTER_LEFT);

        FlowPane tokens = new FlowPane(18, 18);
        tokens.setAlignment(Pos.CENTER_LEFT);
        tokens.getStyleClass().add("board-tokens");
        tokenPanes.put(status, tokens);

        Label more = new Label();
        more.getStyleClass().add("board-more");
        more.setVisible(false);
        more.setManaged(false);
        overflow.put(status, more);

        VBox box = new VBox(10, header, tokens, more);
        box.getStyleClass().addAll("board-group",
                "board-group-" + status.name().toLowerCase(Locale.ROOT));
        box.setFillWidth(true);
        groupBoxes.put(status, box);
        return box;
    }

    /** @return whether the board should go full screen on the chosen monitor */
    private boolean place(Window owner) {
        List<Screen> screens = Screen.getScreens();
        Screen ownerScreen = screens.stream()
                .filter(screen -> owner != null && screen.getBounds().contains(
                        owner.getX() + owner.getWidth() / 2, owner.getY() + owner.getHeight() / 2))
                .findFirst()
                .orElse(Screen.getPrimary());
        int index = screenIndex.getAsInt();
        Screen chosen = index >= 0 && index < screens.size() ? screens.get(index) : null;

        // A missing configured screen, or the screen the POS is on, opens a window.
        if (chosen != null && !chosen.equals(ownerScreen)) {
            Rectangle2D bounds = chosen.getBounds();
            stage.setX(bounds.getMinX());
            stage.setY(bounds.getMinY());
            stage.setWidth(bounds.getWidth());
            stage.setHeight(bounds.getHeight());
            applyScale(bounds.getHeight());
            return true;
        }
        stage.setFullScreen(false);
        stage.setWidth(1100);
        stage.setHeight(680);
        stage.centerOnScreen();
        applyScale(680);
        return false;
    }

    /** Size the board for the screen it sits on: a TV needs larger type than a window. */
    private void applyScale(double height) {
        if (root != null) {
            root.getStyleClass().removeAll("board-compact", "board-large");
            if (height >= 1000) {
                root.getStyleClass().add("board-large");
            } else if (height < 760) {
                root.getStyleClass().add("board-compact");
            }
        }
    }

    private void updateClock() {
        if (clock != null) {
            clock.setText(LocalTime.now().format(CLOCK));
        }
    }

    /**
     * Paints the three groups. The one-second tick only adds what changed, so a board
     * that runs all day does not rebuild its labels every second.
     */
    private void render() {
        if (root == null) {
            return;
        }
        int limit = Math.max(1, displayLimit.getAsInt());
        List<CustomerBoardState.Token> ready = state.visible(OrderStatus.READY, limit);
        List<CustomerBoardState.Token> preparing =
                state.visible(OrderStatus.PREPARING, limit);
        List<CustomerBoardState.Token> waiting = state.visible(OrderStatus.PENDING, limit);
        long now = System.currentTimeMillis();

        List<String> signature = signature(ready, preparing, waiting);
        boolean first = firstRender;
        firstRender = false;
        if (!signature.equals(shownSignature)) {
            if (!first && !seeding) {
                for (CustomerBoardState.Token token : ready) {
                    if (!previousReady.contains(token.orderId())) {
                        highlightUntil.put(token.orderId(), now + HIGHLIGHT_MILLIS);
                    }
                }
            }
            previousReady.clear();
            ready.forEach(token -> previousReady.add(token.orderId()));
            shownSignature = signature;
            repaint(ready, preparing, waiting, now);
        }
        expireHighlights(now);

        boolean nothing = state.isEmpty();
        setGroupVisible(OrderStatus.READY, !nothing);
        setGroupVisible(OrderStatus.PREPARING, !nothing);
        setGroupVisible(OrderStatus.PENDING, !nothing);
        lowerRow.setVisible(!nothing);
        lowerRow.setManaged(!nothing);
        empty.setVisible(nothing);
        empty.setManaged(nothing);
    }

    /** The ids and counts the groups show, so an unchanged board is not repainted. */
    private List<String> signature(List<CustomerBoardState.Token> ready,
                                   List<CustomerBoardState.Token> preparing,
                                   List<CustomerBoardState.Token> waiting) {
        List<String> signature = new ArrayList<>();
        for (OrderStatus status : CustomerBoardState.SHOWN) {
            signature.add(status.name() + "=" + state.count(status));
            List<CustomerBoardState.Token> shownTokens = switch (status) {
                case READY -> ready;
                case PREPARING -> preparing;
                default -> waiting;
            };
            for (CustomerBoardState.Token token : shownTokens) {
                signature.add(token.orderId() + ":" + token.tokenNo());
            }
            signature.add("|");
        }
        return signature;
    }

    private void setGroupVisible(OrderStatus status, boolean visible) {
        VBox box = groupBoxes.get(status);
        if (box != null) {
            box.setVisible(visible);
            box.setManaged(visible);
        }
    }

    private void repaint(List<CustomerBoardState.Token> ready,
                         List<CustomerBoardState.Token> preparing,
                         List<CustomerBoardState.Token> waiting, long now) {
        shown.clear();
        fill(OrderStatus.READY, ready, now);
        fill(OrderStatus.PREPARING, preparing, now);
        fill(OrderStatus.PENDING, waiting, now);
    }

    private void fill(OrderStatus status, List<CustomerBoardState.Token> tokens, long now) {
        List<Label> labels = new ArrayList<>(tokens.size());
        for (CustomerBoardState.Token token : tokens) {
            Label label = token(token, now);
            shown.put(token.orderId(), label);
            labels.add(label);
        }
        tokenPanes.get(status).getChildren().setAll(labels);

        int count = state.count(status);
        counts.get(status).setText(Integer.toString(count));
        int hidden = count - tokens.size();
        Label more = overflow.get(status);
        more.setText(hidden > 0 ? String.format(strings.text("board.more"), hidden) : "");
        more.setVisible(hidden > 0);
        more.setManaged(hidden > 0);
    }

    /** The tint leaves a token when its ten seconds run out, without a repaint. */
    private void expireHighlights(long now) {
        highlightUntil.values().removeIf(until -> until <= now);
        for (Map.Entry<String, Label> entry : shown.entrySet()) {
            if (!highlightUntil.containsKey(entry.getKey())
                    && entry.getValue().getStyleClass().contains("board-token-new")) {
                entry.getValue().getStyleClass().remove("board-token-new");
            }
        }
    }

    private Label token(CustomerBoardState.Token token, long now) {
        Label label = new Label("%03d".formatted(token.tokenNo()));
        label.getStyleClass().addAll("board-token", "mono", groupStyle(token.status()));
        label.setAccessibleText(strings.text(groupKey(token.status())) + " " + label.getText());
        Long until = highlightUntil.get(token.orderId());
        if (until != null && until > now) {
            label.getStyleClass().add("board-token-new");
            Motion.highlight(label);
        }
        return label;
    }

    private static String groupKey(OrderStatus status) {
        return switch (status) {
            case READY -> "board.readyGroup";
            case PREPARING -> "board.preparingGroup";
            default -> "board.waitingGroup";
        };
    }

    /** The screen says "waiting", the status is PENDING; keep the two names apart. */
    private static String groupStyle(OrderStatus status) {
        return switch (status) {
            case READY -> "board-token-ready";
            case PREPARING -> "board-token-preparing";
            default -> "board-token-waiting";
        };
    }
}
