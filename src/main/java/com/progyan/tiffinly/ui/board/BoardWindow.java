package com.progyan.tiffinly.ui.board;

import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.motion.Motion;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;

/**
 * The customer ready board: the newest ready tokens on their own stage.
 *
 * <p>Full-screen on the monitor chosen in Settings when it exists; otherwise a
 * resizable window on the available screen, so the board never blocks the POS.
 * Tokens come from {@link ReadyBoardState}, which is filled from one database read
 * and then only from committed status events. A token that becomes ready while the
 * board is open is highlighted for ten seconds. The limit is the display count from
 * Settings.
 */
public final class BoardWindow {

    private static final long HIGHLIGHT_MILLIS = 10_000;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");

    private final Strings strings;
    private final OrderService orders;
    private final ReadyBoardState state;
    private final IntSupplier displayLimit;
    private final IntSupplier screenIndex;
    private final Supplier<String> branchName;
    private final TilePane tokens = new TilePane();
    private final Label empty = new Label();
    private final Map<String, Long> highlightUntil = new HashMap<>();
    private final Map<String, Label> shown = new HashMap<>();
    private final Timeline ticker;
    private final ExecutorService loader = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "board-loader");
        thread.setDaemon(true);
        return thread;
    });

    private Stage stage;
    private VBox root;
    private Label clock;
    private List<String> shownOrder = List.of();
    private boolean firstRender = true;

    public BoardWindow(Strings strings, OrderService orders, ReadyBoardState state,
                       IntSupplier displayLimit, IntSupplier screenIndex,
                       Supplier<String> branchName) {
        this.strings = strings;
        this.orders = orders;
        this.state = state;
        this.displayLimit = displayLimit;
        this.screenIndex = screenIndex;
        this.branchName = branchName;

        tokens.getStyleClass().add("board-tokens");
        tokens.setHgap(22);
        tokens.setVgap(22);
        tokens.setAlignment(Pos.CENTER);

        empty.textProperty().bind(strings.bind("board.empty"));
        empty.getStyleClass().add("board-empty");
        empty.setWrapText(true);

        ticker = new Timeline(new KeyFrame(Duration.seconds(1), event -> {
            updateClock();
            if (stage != null && stage.isShowing()) {
                render();
            }
        }));
        ticker.setCycleCount(Timeline.INDEFINITE);

        // Events arrive on the thread that committed the change; the board redraws on FX.
        state.addListener(() -> Platform.runLater(this::render));
        strings.localeProperty().addListener((observable, previous, current) -> render());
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

    /** Reads the ready orders again; the board is rebuilt after a restart this way. */
    private void refresh() {
        loader.submit(() -> {
            // A snapshot read that races an event is dropped and read again.
            for (int attempt = 0; attempt < 3; attempt++) {
                long revision = state.revision();
                List<Order> active;
                try {
                    active = orders.activeOrders();
                } catch (RuntimeException failure) {
                    return;
                }
                if (state.seed(revision, active)) {
                    return;
                }
            }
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

        Label collect = new Label();
        collect.textProperty().bind(strings.bind("board.collect"));
        collect.getStyleClass().add("board-collect");
        collect.setWrapText(true);

        root = new VBox(28, header, tokens, empty, collect);
        root.getStyleClass().add("board");
        root.setAlignment(Pos.CENTER);
        if ("ne".equals(strings.locale().getLanguage())) {
            root.getStyleClass().add("nepali");
        }
        strings.localeProperty().addListener((observable, previous, current) -> {
            root.getStyleClass().remove("nepali");
            if ("ne".equals(current.getLanguage())) {
                root.getStyleClass().add("nepali");
            }
        });

        Scene scene = new Scene(root, 900, 580);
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
        stage.setWidth(900);
        stage.setHeight(580);
        stage.centerOnScreen();
        applyScale(580);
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
     * Paints the visible tokens. The one-second tick only adds what changed, so a
     * board that runs all day does not rebuild its labels every second.
     */
    private void render() {
        int limit = Math.max(1, displayLimit.getAsInt());
        // The whole ready set, not only the visible part, so a token that was hidden
        // by a lower limit does not flash when the limit grows.
        List<ReadyBoardState.Token> all = state.visible(Integer.MAX_VALUE);
        List<ReadyBoardState.Token> ready = all.subList(0, Math.min(limit, all.size()));
        long now = System.currentTimeMillis();
        List<String> order = ready.stream().map(ReadyBoardState.Token::orderId).toList();

        boolean first = firstRender;
        firstRender = false;
        if (!order.equals(shownOrder)) {
            if (!first) {
                for (String id : order) {
                    if (!shownOrder.contains(id)) {
                        highlightUntil.put(id, now + HIGHLIGHT_MILLIS);
                    }
                }
            }
            shownOrder = order;
            repaint(ready, now);
        }
        expireHighlights(now);

        boolean isEmpty = ready.isEmpty();
        empty.setVisible(isEmpty);
        empty.setManaged(isEmpty);
    }

    private void repaint(List<ReadyBoardState.Token> ready, long now) {
        int count = ready.size();
        // Squarish grid: three tokens in one row, twelve in four columns of three.
        tokens.setPrefColumns(count <= 3 ? Math.max(1, count)
                : (int) Math.ceil(Math.sqrt(count)));

        shown.clear();
        List<Label> labels = new ArrayList<>(count);
        for (ReadyBoardState.Token token : ready) {
            Label label = token(token, now);
            shown.put(token.orderId(), label);
            labels.add(label);
        }
        tokens.getChildren().setAll(labels);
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

    private Label token(ReadyBoardState.Token token, long now) {
        Label label = new Label("%03d".formatted(token.tokenNo()));
        label.getStyleClass().addAll("board-token", "mono");
        Long until = highlightUntil.get(token.orderId());
        if (until != null && until > now) {
            label.getStyleClass().add("board-token-new");
            Motion.highlight(label);
        }
        return label;
    }
}
