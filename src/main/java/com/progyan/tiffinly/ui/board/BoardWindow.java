package com.progyan.tiffinly.ui.board;

import com.progyan.tiffinly.ui.demo.DemoOrder;
import com.progyan.tiffinly.ui.demo.DemoStatus;
import com.progyan.tiffinly.ui.demo.DemoStore;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.motion.Motion;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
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
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * The customer ready board: the newest ready tokens on their own stage.
 *
 * <p>Full-screen on a second monitor when one exists; with a single monitor it
 * opens as a resizable window on the available screen, so it never blocks POS.
 * A token that becomes ready while the board is open is highlighted for ten
 * seconds. Everything is demo state, marked as such.
 */
public final class BoardWindow {

    private static final long HIGHLIGHT_MILLIS = 10_000;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");

    private final Strings strings;
    private final DemoStore demo;
    private final IntSupplier displayLimit;
    private final Supplier<String> branchName;
    private final TilePane tokens = new TilePane();
    private final Label empty = new Label();
    private final Map<String, Long> highlightUntil = new HashMap<>();
    private final Timeline ticker;

    private Stage stage;
    private VBox root;
    private Label clock;
    private Set<String> knownReady = new HashSet<>();
    private boolean firstRender = true;

    public BoardWindow(Strings strings, DemoStore demo, IntSupplier displayLimit,
                       Supplier<String> branchName) {
        this.strings = strings;
        this.demo = demo;
        this.displayLimit = displayLimit;
        this.branchName = branchName;

        tokens.getStyleClass().add("board-tokens");
        tokens.setPrefColumns(3);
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

        demo.addListener(() -> {
            if (stage != null && stage.isShowing()) {
                render();
            }
        });
        strings.localeProperty().addListener((observable, previous, current) -> render());
    }

    /** Ready orders newest first, capped at the display limit. */
    static List<DemoOrder> readyOrders(DemoStore demo, int limit) {
        return demo.orders().stream()
                .filter(order -> order.status() == DemoStatus.READY)
                .sorted(Comparator.comparingInt(DemoOrder::token).reversed())
                .limit(limit)
                .toList();
    }

    /** Open the board, or bring it back to the front when it is already showing. */
    public void show(Window owner) {
        if (stage == null) {
            build(owner);
        }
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

        Label chip = new Label();
        chip.textProperty().bind(strings.bind("ui.demo"));
        chip.accessibleTextProperty().bind(chip.textProperty());
        chip.getStyleClass().add("chip");

        HBox header = new HBox(16, branch, title, chip, clock);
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

    /** @return whether the board should go full screen on the second monitor */
    private boolean place(Window owner) {
        List<Screen> screens = Screen.getScreens();
        Screen ownerScreen = screens.stream()
                .filter(screen -> owner != null && screen.getBounds().contains(
                        owner.getX() + owner.getWidth() / 2, owner.getY() + owner.getHeight() / 2))
                .findFirst()
                .orElse(Screen.getPrimary());
        Screen second = screens.stream()
                .filter(screen -> !screen.equals(ownerScreen))
                .findFirst()
                .orElse(null);

        if (second != null) {
            Rectangle2D bounds = second.getBounds();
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

    private void render() {
        List<DemoOrder> ready = readyOrders(demo, Math.max(1, displayLimit.getAsInt()));
        long now = System.currentTimeMillis();
        Set<String> current = new HashSet<>();
        for (DemoOrder order : ready) {
            current.add(order.id());
            if (!firstRender && !knownReady.contains(order.id())) {
                highlightUntil.put(order.id(), now + HIGHLIGHT_MILLIS);
            }
        }
        knownReady = current;
        firstRender = false;
        highlightUntil.values().removeIf(until -> until <= now);

        tokens.getChildren().setAll(ready.stream().map(order -> token(order, now)).toList());
        boolean isEmpty = ready.isEmpty();
        empty.setVisible(isEmpty);
        empty.setManaged(isEmpty);
    }

    private Label token(DemoOrder order, long now) {
        Label label = new Label(order.tokenLabel());
        label.getStyleClass().addAll("board-token", "mono");
        Long until = highlightUntil.get(order.id());
        if (until != null && until > now) {
            label.getStyleClass().add("board-token-new");
            Motion.highlight(label);
        }
        return label;
    }
}
