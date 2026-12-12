package com.progyan.tiffinly.ui.shell;

import com.progyan.tiffinly.backup.BackupService;
import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.common.BusinessDay;
import com.progyan.tiffinly.hardware.audio.AnnouncementService;
import com.progyan.tiffinly.hardware.printer.PrintService;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.payments.PaymentService;
import com.progyan.tiffinly.reports.ReportService;
import com.progyan.tiffinly.settings.SettingsService;
import com.progyan.tiffinly.ui.OrderStatusUpdates;
import com.progyan.tiffinly.ui.PaymentChoice;
import com.progyan.tiffinly.ui.board.BoardWindow;
import com.progyan.tiffinly.ui.board.CustomerBoardState;
import com.progyan.tiffinly.ui.component.BrandMark;
import com.progyan.tiffinly.ui.component.Dialogs;
import com.progyan.tiffinly.ui.icons.Lucide;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.motion.Motion;
import com.progyan.tiffinly.ui.screen.CashView;
import com.progyan.tiffinly.ui.screen.KitchenView;
import com.progyan.tiffinly.ui.screen.MenuView;
import com.progyan.tiffinly.ui.screen.OrdersView;
import com.progyan.tiffinly.ui.screen.PosView;
import com.progyan.tiffinly.ui.screen.ReportsView;
import com.progyan.tiffinly.ui.screen.SettingsView;
import com.progyan.tiffinly.ui.screen.ShownView;
import javafx.beans.binding.Bindings;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The application shell: one content area, a left navigation rail of seven
 * screens, and a language switch.
 *
 * <p>Selecting a rail entry swaps the view in place; views are created on first
 * use and kept. Layout and wiring only, no business rules.
 */
public final class Shell {

    /** Shown in the rail footer; raise it when the product version changes. */
    private static final String VERSION = "0.1";

    private final Strings strings;
    private final MenuService menuService;
    private final CashService cashService;
    private final OrderService orderService;
    private final PaymentService paymentService;
    private final ReportService reportService;
    private final PrintService printService;
    private final AnnouncementService announcementService;
    private final CustomerBoardState boardState;
    private final OrderStatusUpdates statusUpdates;
    private final BackupService backupService;
    private final SettingsService settingsService;
    private final Supplier<List<Screen>> screens;
    private final BoardWindow board;
    private final BorderPane root = new BorderPane();
    private final StackPane content = new StackPane();
    private final Map<ViewId, ToggleButton> navButtons = new EnumMap<>(ViewId.class);
    private final Map<ViewId, Node> views = new EnumMap<>(ViewId.class);

    private ViewId current;
    private Consumer<String> titleListener;

    public Shell(Strings strings, MenuService menuService, CashService cashService,
                 OrderService orderService, PaymentService paymentService,
                 ReportService reportService, PrintService printService,
                 AnnouncementService announcementService,
                 CustomerBoardState boardState, OrderStatusUpdates statusUpdates,
                 BackupService backupService, SettingsService settingsService) {
        this(strings, menuService, cashService, orderService, paymentService, reportService,
                printService, announcementService, boardState, statusUpdates, backupService,
                settingsService, Screen::getScreens);
    }

    /**
     * @param screens the displays the Settings picker offers; the app passes the real
     *                ones, and a visual test passes a fixed list so its baseline does
     *                not change when a monitor is plugged in
     */
    public Shell(Strings strings, MenuService menuService, CashService cashService,
                 OrderService orderService, PaymentService paymentService,
                 ReportService reportService, PrintService printService,
                 AnnouncementService announcementService,
                 CustomerBoardState boardState, OrderStatusUpdates statusUpdates,
                 BackupService backupService,
                 SettingsService settingsService, Supplier<List<Screen>> screens) {
        this.strings = strings;
        this.screens = screens;
        this.menuService = menuService;
        this.cashService = cashService;
        this.orderService = orderService;
        this.paymentService = paymentService;
        this.reportService = reportService;
        this.printService = printService;
        this.announcementService = announcementService;
        this.boardState = boardState;
        this.statusUpdates = statusUpdates;
        this.backupService = backupService;
        this.settingsService = settingsService;
        this.board = new BoardWindow(strings, orderService, boardState,
                () -> settingsService.current().displayMaxTokens(),
                () -> settingsService.current().displayScreenIndex(),
                () -> settingsService.current().businessName());

        root.getStyleClass().add("shell");
        content.getStyleClass().add("content");
        applyLanguage(strings.locale());
        strings.localeProperty().addListener(
                (observable, previous, current) -> applyLanguage(current));

        root.setLeft(rail());
        root.setCenter(content);

        select(initialView());
    }

    /**
     * Development override only: {@code -Dtiffinly.ui.view=menu} opens that screen
     * first, so a screen can be inspected without clicking through the rail.
     */
    private static ViewId initialView() {
        String requested = System.getProperty("tiffinly.ui.view", "pos");
        for (ViewId id : ViewId.values()) {
            if (id.name().equalsIgnoreCase(requested)) {
                return id;
            }
        }
        return ViewId.POS;
    }

    public Parent node() {
        return root;
    }

    /** The window title follows the visible screen, so the OS window names it. */
    public void setTitleListener(Consumer<String> listener) {
        this.titleListener = listener;
        notifyTitle();
    }

    private void notifyTitle() {
        if (titleListener != null && current != null) {
            titleListener.accept(strings.text(current.labelKey()));
        }
    }


    /** Nepali uses the bundled Devanagari face; Latin keeps IBM Plex Sans. */
    private void applyLanguage(Locale locale) {
        boolean nepali = "ne".equals(locale.getLanguage());
        root.getStyleClass().remove("nepali");
        if (nepali) {
            root.getStyleClass().add("nepali");
        }
        Dialogs.setNepali(nepali);
    }

    /** The screen currently shown. */
    public ViewId current() {
        return current;
    }

    /** Show a screen and mark its rail entry selected. */
    public void select(ViewId id) {
        navButtons.get(id).setSelected(true);
        boolean exists = views.containsKey(id);
        Node view = views.computeIfAbsent(id, this::createView);
        content.getChildren().setAll(view);
        // A kept screen reads its data again, so a menu edit, a sale or a session
        // change shows on every screen that mirrors it.
        if (exists && view instanceof ShownView shown) {
            shown.onShown();
        }
        current = id;
        Motion.fadeIn(content);
        notifyTitle();
    }

    /**
     * Ctrl+1..Ctrl+7 select the seven screens, Ctrl+F focuses the Orders search, and
     * the POS keys work while it is on screen: Ctrl+Enter saves, F1-F5 pick a payment
     * mode, digits/Esc follow the POS quantity rule. Orders adds Ctrl+P for a reprint
     * and Ctrl+R for the announcement.
     */
    public void installShortcuts(Scene scene) {
        for (ViewId id : ViewId.values()) {
            scene.getAccelerators().put(
                    KeyCombination.keyCombination("Shortcut+" + id.digit()),
                    () -> select(id));
        }
        scene.getAccelerators().put(KeyCombination.keyCombination("Shortcut+Enter"),
                () -> onPos(PosView::saveFromKeyboard));
        scene.getAccelerators().put(KeyCombination.keyCombination("Shortcut+F"), () -> {
            if (current == ViewId.ORDERS && views.get(ViewId.ORDERS) instanceof OrdersView orders) {
                orders.focusSearch();
            }
        });
        // Ctrl+R repeats the announcement for the selected ready order.
        scene.getAccelerators().put(KeyCombination.keyCombination("Shortcut+R"), () -> {
            if (current == ViewId.ORDERS && views.get(ViewId.ORDERS) instanceof OrdersView orders) {
                orders.announceFromKeyboard();
            }
        });
        // Ctrl+P reprints the selected order; reprint is a new print job.
        scene.getAccelerators().put(KeyCombination.keyCombination("Shortcut+P"), () -> {
            if (current == ViewId.ORDERS && views.get(ViewId.ORDERS) instanceof OrdersView orders) {
                orders.reprintFromKeyboard();
            }
        });
        PaymentChoice[] choices = PaymentChoice.values();
        for (int index = 0; index < choices.length; index++) {
            PaymentChoice choice = choices[index];
            scene.getAccelerators().put(
                    KeyCombination.keyCombination("F" + (index + 1)),
                    () -> onPos(pos -> pos.selectPayment(choice)));
        }
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (current != ViewId.POS || event.isControlDown() || event.isAltDown() || event.isMetaDown()) {
                return;
            }
            onPos(pos -> pos.handleKey(event));
        });
    }

    private void onPos(Consumer<PosView> action) {
        if (current == ViewId.POS && views.get(ViewId.POS) instanceof PosView pos) {
            action.accept(pos);
        }
    }

    private Node createView(ViewId id) {
        return switch (id) {
            case POS -> new PosView(strings, menuService, cashService, orderService,
                    settingsService.current().defaultPaymentMode());
            case ORDERS -> new OrdersView(strings, orderService, paymentService, printService,
                    announcementService,
                    PaymentChoice.of(settingsService.current().defaultPaymentMode()).method(),
                    this::showBoard);
            case KITCHEN -> new KitchenView(strings, orderService, statusUpdates);
            case MENU -> new MenuView(strings, menuService);
            case CASH -> new CashView(strings, cashService);
            case REPORTS -> new ReportsView(strings, reportService, this::businessToday);
            case SETTINGS -> new SettingsView(strings, settingsService, printService,
                    announcementService, backupService, this::showBoard, screens);
        };
    }

    /** The business date of now, from the configured cutoff; reports start here. */
    private LocalDate businessToday() {
        LocalTime cutoff = settingsService.current().businessDayCutoff();
        return BusinessDay.dateFor(LocalDateTime.now(),
                cutoff == null ? LocalTime.MIDNIGHT : cutoff);
    }

    /** The customer ready board is its own stage, owned by the shell. */
    private void showBoard() {
        board.show(root.getScene() == null ? null : root.getScene().getWindow());
    }

    private Node rail() {
        VBox rail = new VBox();
        rail.getStyleClass().add("rail");
        rail.setPrefWidth(184);
        rail.setMinWidth(184);

        VBox nav = new VBox(2);
        ToggleGroup navGroup = new ToggleGroup();
        nav.getChildren().addAll(
                groupLabel("rail.sell"),
                navButton(ViewId.POS, navGroup),
                navButton(ViewId.ORDERS, navGroup),
                navButton(ViewId.KITCHEN, navGroup),
                groupLabel("rail.manage"),
                navButton(ViewId.MENU, navGroup),
                navButton(ViewId.CASH, navGroup),
                navButton(ViewId.REPORTS, navGroup));
        onSelection(navGroup, selected -> select((ViewId) selected.getUserData()));
        VBox.setVgrow(nav, Priority.ALWAYS);

        ToggleButton settings = navButton(ViewId.SETTINGS, navGroup);
        rail.getChildren().addAll(brand(), nav, settings, languageBar(), footer());
        return rail;
    }

    /** Mark, wordmark and a hairline; the product lockup at the top of the rail. */
    private Node brand() {
        Label wordmark = new Label();
        wordmark.textProperty().bind(strings.bind("app.title"));
        wordmark.getStyleClass().add("rail-wordmark");

        HBox lockup = new HBox(10, new BrandMark(28), wordmark);
        lockup.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        lockup.getStyleClass().add("rail-brand");
        return lockup;
    }

    /** Branch and version: quiet, at the foot of the rail. */
    private Node footer() {
        Label branch = new Label(settingsService.current().businessName());
        branch.getStyleClass().add("rail-branch");
        branch.setWrapText(true);

        Label version = new Label();
        version.textProperty().bind(Bindings.createStringBinding(
                () -> String.format(strings.text("rail.version"), VERSION),
                strings.localeProperty()));
        version.getStyleClass().add("rail-version");

        VBox footer = new VBox(2, branch, version);
        footer.getStyleClass().add("rail-footer");
        return footer;
    }

    private Label groupLabel(String key) {
        Label label = new Label();
        label.textProperty().bind(strings.bind(key));
        label.getStyleClass().add("rail-group");
        return label;
    }

    private ToggleButton navButton(ViewId id, ToggleGroup group) {
        Node glyph = Lucide.icon(id.icon(), 17);
        glyph.getStyleClass().add("nav-icon");
        Label text = new Label();
        text.textProperty().bind(strings.bind(id.labelKey()));
        text.getStyleClass().add("nav-label");

        HBox graphic = new HBox(10, glyph, text);
        ToggleButton button = new ToggleButton();
        button.setGraphic(graphic);
        button.setUserData(id);
        button.setToggleGroup(group);
        button.getStyleClass().add("nav-button");
        button.setMaxWidth(Double.MAX_VALUE);
        navButtons.put(id, button);
        return button;
    }

    private Node languageBar() {
        HBox bar = new HBox();
        bar.getStyleClass().add("lang-bar");

        ToggleGroup group = new ToggleGroup();
        for (Locale locale : Strings.supported()) {
            ToggleButton button = new ToggleButton();
            button.textProperty().bind(strings.bind("lang." + locale.getLanguage()));
            button.setUserData(locale);
            button.setToggleGroup(group);
            button.getStyleClass().add("lang-button");
            if (locale.equals(strings.locale())) {
                button.setSelected(true);
            }
            bar.getChildren().add(button);
        }
        onSelection(group, selected -> strings.setLocale((Locale) selected.getUserData()));
        // Mirror a language change made in Settings on the rail switch.
        strings.localeProperty().addListener((observable, previous, current) -> {
            for (Toggle toggle : group.getToggles()) {
                if (toggle.getUserData().equals(current)) {
                    toggle.setSelected(true);
                    return;
                }
            }
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        bar.getChildren().add(spacer);
        return bar;
    }

    /**
     * Run an action when a toggle is picked; a group whose selected toggle is
     * cleared (clicking the active entry) keeps its previous selection instead.
     */
    private static void onSelection(ToggleGroup group, Consumer<Toggle> action) {
        group.selectedToggleProperty().addListener((observable, previous, selected) -> {
            if (selected == null) {
                group.selectToggle(previous);
            } else {
                action.accept(selected);
            }
        });
    }
}
