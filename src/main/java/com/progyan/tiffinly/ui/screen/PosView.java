package com.progyan.tiffinly.ui.screen;

import com.progyan.tiffinly.cash.CashException;
import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.cash.CashSession;
import com.progyan.tiffinly.menu.Category;
import com.progyan.tiffinly.menu.MenuItem;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.settings.PaymentMode;
import com.progyan.tiffinly.ui.component.Dialogs;
import com.progyan.tiffinly.ui.component.EmptyState;
import com.progyan.tiffinly.ui.component.Skeleton;
import com.progyan.tiffinly.ui.demo.DemoLine;
import com.progyan.tiffinly.ui.demo.DemoOrder;
import com.progyan.tiffinly.ui.demo.DemoPayment;
import com.progyan.tiffinly.ui.demo.DemoStore;
import com.progyan.tiffinly.ui.format.Money;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.icons.Icon;
import com.progyan.tiffinly.ui.motion.Motion;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.Duration;

/**
 * Point of sale: category tabs and the item grid on the left, the current order
 * and its total on the right.
 *
 * <p>The catalog comes from {@link MenuService} off the FX thread: only available,
 * unarchived categories get a tab, and an unavailable item stays visible but
 * disabled. The cart and the order it becomes live in the {@link DemoStore}, which
 * stands in for the unbuilt orders feature; saving still requires a real open cash
 * session, so the session gate is genuine.
 *
 * <p>Keyboard: {@code Ctrl+Enter} saves, {@code F1}-{@code F5} pick a payment mode,
 * {@code Esc} deselects a line or clears the cart, and digits either build the
 * selected line's quantity or quick-add one of the first nine items.
 */
public final class PosView extends BorderPane {

    private static final double GRID_GAP = 10;
    private static final double MIN_TILE_WIDTH = 132;
    private static final int MAX_COLUMNS = 6;

    private final Strings strings;
    private final MenuService menu;
    private final CashService cash;
    private final DemoStore demo;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "pos-screen");
        thread.setDaemon(true);
        return thread;
    });

    private final FlowPane categoryBar = new FlowPane(8, 8);
    private final TilePane itemGrid = new TilePane();
    private final VBox cartLines = new VBox();
    private final EmptyState cartEmpty;
    private final Skeleton skeleton = Skeleton.cards(9);
    private final Label totalValue = new Label();
    private final Label lastToken = new Label();
    private final Button saveButton = new Button();
    private final ToggleGroup paymentGroup = new ToggleGroup();
    private final StackPane tokenLayer = new StackPane();
    private final Label tokenValue = new Label();
    private VBox tokenCard;

    private List<MenuItem> items = List.of();
    private Category shownCategory;
    private DemoPayment payment;
    private String selectedItemId;
    private String quantityBuffer = "";
    private final BooleanProperty saving = new SimpleBooleanProperty(false);

    public PosView(Strings strings, MenuService menu, CashService cash, DemoStore demo,
                   PaymentMode defaultPayment) {
        this.strings = strings;
        this.menu = menu;
        this.cash = cash;
        this.demo = demo;
        this.payment = DemoPayment.valueOf(defaultPayment.name());
        this.cartEmpty = new EmptyState(strings, Icon.CART,
                "pos.cart.emptyTitle", "pos.cart.empty");

        getStyleClass().add("pos");
        setTop(header());
        setCenter(new StackPane(body(), tokenOverlay()));
        strings.localeProperty().addListener((observable, previous, current) -> relabel());
        demo.addListener(this::refreshCart);
        refreshCart();
        load();
    }

    private Node header() {
        Label chip = boundLabel("ui.demo", "chip");
        chip.accessibleTextProperty().bind(chip.textProperty());
        HBox header = new HBox(boundLabel("nav.pos", "view-title"), chip);
        header.getStyleClass().add("view-header");
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private Node body() {
        VBox items = new VBox(10, categoryBar, itemScroll());
        items.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(items, Priority.ALWAYS);

        return new HBox(16, items, cartPane());
    }

    private Node itemScroll() {
        itemGrid.setHgap(10);
        itemGrid.setVgap(10);
        itemGrid.setTileAlignment(Pos.TOP_LEFT);
        itemGrid.setMaxWidth(Double.MAX_VALUE);

        ScrollPane scroll = new ScrollPane(itemGrid);
        scroll.getStyleClass().add("item-scroll");
        scroll.setMaxWidth(Double.MAX_VALUE);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        scroll.viewportBoundsProperty().addListener(
                (observable, previous, bounds) -> sizeTiles(bounds.getWidth()));

        skeleton.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        skeleton.setVisible(false);
        skeleton.setManaged(false);
        StackPane area = new StackPane(scroll, skeleton);
        area.setAlignment(Pos.TOP_LEFT);
        VBox.setVgrow(area, Priority.ALWAYS);
        return area;
    }

    /** Hold the grid's space while the catalog loads. */
    private void showSkeleton(boolean visible) {
        skeleton.setVisible(visible);
        skeleton.setManaged(visible);
    }

    /** Fit as many readable cards as the grid width allows, and let them grow. */
    private void sizeTiles(double width) {
        if (width <= 0) {
            return;
        }
        int columns = (int) Math.floor((width + GRID_GAP) / (MIN_TILE_WIDTH + GRID_GAP));
        columns = Math.max(2, Math.min(MAX_COLUMNS, columns));
        // A hair narrower than an exact fit, so rounding never drops a column.
        double tileWidth = Math.floor((width - GRID_GAP * (columns - 1)) / columns) - 0.5;
        itemGrid.setPrefColumns(columns);
        itemGrid.setPrefTileWidth(tileWidth);
        itemGrid.setPrefTileHeight(96);
    }

    private Node tokenOverlay() {
        tokenValue.getStyleClass().addAll("token-value", "mono");
        VBox card = new VBox(4, boundLabel("pos.token", "token-label"), tokenValue);
        card.getStyleClass().add("token-card");
        card.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);

        tokenCard = card;
        tokenLayer.getChildren().add(card);
        tokenLayer.getStyleClass().add("token-layer");
        tokenLayer.setMouseTransparent(true);
        tokenLayer.setVisible(false);
        tokenLayer.setManaged(false);
        return tokenLayer;
    }

    // --- catalog --------------------------------------------------------------

    private void load() {
        showSkeleton(true);
        worker.submit(() -> {
            try {
                List<Category> categories = menu.categories(false).stream()
                        .filter(Category::available)
                        .toList();
                List<MenuItem> sellable = menu.items(false);
                CashSession session = cash.currentSession().orElse(null);
                Platform.runLater(() -> render(categories, sellable));
            } catch (RuntimeException failure) {
                Platform.runLater(this::showLoadFailure);
            }
        });
    }

    private void render(List<Category> categories, List<MenuItem> sellable) {
        showSkeleton(false);
        String shownId = shownCategory == null ? null : shownCategory.id();
        items = sellable;

        ToggleGroup group = new ToggleGroup();
        List<ToggleButton> tabs = new ArrayList<>();
        categoryBar.getChildren().clear();
        for (Category category : categories) {
            ToggleButton tab = new ToggleButton(category.name());
            tab.getStyleClass().add("category-button");
            // Keep the full category name; the bar is the first thing a cashier reads.
            tab.setMinWidth(Region.USE_PREF_SIZE);
            tab.setToggleGroup(group);
            tab.setUserData(category);
            tabs.add(tab);
            categoryBar.getChildren().add(tab);
        }
        group.selectedToggleProperty().addListener((observable, previous, selected) -> {
            if (selected == null) {
                group.selectToggle(previous);
            } else {
                showCategory((Category) selected.getUserData());
            }
        });

        if (tabs.isEmpty()) {
            shownCategory = null;
            showGridState(new EmptyState(strings, Icon.UTENSILS,
                    "pos.menu.emptyTitle", "pos.menu.empty"));
            return;
        }
        int index = 0;
        for (int candidate = 0; candidate < categories.size(); candidate++) {
            if (categories.get(candidate).id().equals(shownId)) {
                index = candidate;
                break;
            }
        }
        tabs.get(index).setSelected(true);
    }

    private void showLoadFailure() {
        showSkeleton(false);
        shownCategory = null;
        categoryBar.getChildren().clear();
        Button retry = new Button(strings.text("common.retry"));
        retry.getStyleClass().add("button");
        retry.setOnAction(event -> load());
        showGridState(new EmptyState(strings, Icon.UTENSILS,
                "pos.load.failedTitle", "pos.load.failed", retry));
    }

    /** One full-width state in place of the product grid. */
    private void showGridState(Node state) {
        itemGrid.setPrefColumns(1);
        itemGrid.setPrefTileWidth(Region.USE_COMPUTED_SIZE);
        itemGrid.getChildren().setAll(state);
    }

    private void showCategory(Category category) {
        shownCategory = category;
        List<Node> cards = items.stream()
                .filter(item -> item.categoryId().equals(category.id()))
                .map(this::itemButton)
                .toList();
        if (cards.isEmpty()) {
            showGridState(new EmptyState(strings, Icon.UTENSILS,
                    "pos.items.emptyTitle", "pos.items.empty"));
        } else {
            itemGrid.getChildren().setAll(cards);
            sizeTiles(itemGrid.getWidth());
        }
    }

    /** Available items of a category, in stored order; the first nine are the digit keys. */
    private List<MenuItem> sellableItemsOf(Category category) {
        return items.stream()
                .filter(item -> item.categoryId().equals(category.id()))
                .filter(MenuItem::available)
                .toList();
    }

    private Node itemButton(MenuItem item) {
        Label price = new Label(strings.money(item.pricePaisa()));
        price.getStyleClass().addAll("item-price", "mono");

        Button button = new Button(item.name());
        button.setGraphic(price);
        button.setContentDisplay(ContentDisplay.BOTTOM);
        button.setGraphicTextGap(4);
        button.setWrapText(true);
        button.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        button.getStyleClass().add("item-button");
        button.setDisable(!item.available());
        button.setOnAction(event -> addToCart(item));
        return button;
    }

    // --- cart -----------------------------------------------------------------

    private Node cartPane() {
        cartLines.getStyleClass().add("cart-lines");

        ScrollPane lines = new ScrollPane(cartLines);
        lines.setFitToWidth(true);
        lines.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(lines, Priority.ALWAYS);

        Label cartTitle = boundLabel("pos.cart", "section-title");
        lastToken.getStyleClass().addAll("hint", "mono", "last-token");
        lastToken.setVisible(false);
        lastToken.setManaged(false);
        Region headSpacer = new Region();
        HBox.setHgrow(headSpacer, Priority.ALWAYS);
        HBox cartHead = new HBox(8, cartTitle, headSpacer, lastToken);
        cartHead.setAlignment(Pos.CENTER_LEFT);

        Label totalLabel = boundLabel("pos.total", "total-label");
        totalValue.getStyleClass().addAll("total-value", "mono");
        Region totalSpacer = new Region();
        HBox.setHgrow(totalSpacer, Priority.ALWAYS);
        HBox totalRow = new HBox(totalLabel, totalSpacer, totalValue);
        totalRow.setAlignment(Pos.CENTER_LEFT);

        saveButton.textProperty().bind(Bindings.when(saving)
                .then(strings.bind("pos.saving"))
                .otherwise(strings.bind("pos.save")));
        saveButton.getStyleClass().addAll("button", "save-button");
        saveButton.setMaxWidth(Double.MAX_VALUE);
        saveButton.setDisable(true);
        saveButton.setOnAction(event -> save());

        lastToken.accessibleTextProperty().bind(lastToken.textProperty());

        Label saveHint = boundLabel("pos.save.hint", "hint");
        saveHint.setWrapText(true);

        Label shortcuts = boundLabel("pos.shortcuts", "hint");
        shortcuts.setWrapText(true);

        VBox cart = new VBox(10,
                cartHead, lines, totalRow, paymentBar(), saveButton, shortcuts, saveHint);
        cart.getStyleClass().addAll("surface", "cart");
        cart.setPrefWidth(340);
        cart.setMinWidth(320);
        return cart;
    }

    private Node paymentBar() {
        FlowPane bar = new FlowPane();
        bar.getStyleClass().add("pay-bar");
        bar.setHgap(6);
        bar.setVgap(6);

        DemoPayment[] modes = DemoPayment.values();
        for (int index = 0; index < modes.length; index++) {
            DemoPayment mode = modes[index];
            ToggleButton button = new ToggleButton();
            button.textProperty().bind(strings.bind(mode.labelKey()));
            button.getStyleClass().add("pay-button");
            button.setUserData(mode);
            button.setToggleGroup(paymentGroup);
            Label key = new Label("F" + (index + 1));
            key.getStyleClass().add("shortcut");
            button.setGraphic(key);
            button.setContentDisplay(ContentDisplay.LEFT);
            button.setGraphicTextGap(6);
            if (mode == payment) {
                button.setSelected(true);
            }
            bar.getChildren().add(button);
        }
        paymentGroup.selectedToggleProperty().addListener((observable, previous, selected) -> {
            if (selected == null) {
                paymentGroup.selectToggle(previous);
            } else {
                payment = (DemoPayment) selected.getUserData();
            }
        });
        return bar;
    }

    private Node cartLine(DemoLine line) {
        Label name = new Label(line.name());
        name.getStyleClass().add("item-name");
        name.setWrapText(true);
        Label lineTotal = new Label(strings.money(line.lineTotalPaisa()));
        lineTotal.getStyleClass().addAll("hint", "mono");

        VBox text = new VBox(2, name, lineTotal);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button minus = new Button("\u2212");
        minus.getStyleClass().add("qty-button");
        minus.setAccessibleText(String.format(strings.text("pos.qty.decrease"), line.name()));
        minus.setOnAction(event -> change(line.itemId(), -1));

        Label quantityLabel = new Label(Integer.toString(line.quantity()));
        quantityLabel.getStyleClass().addAll("qty-value", "mono");

        Button plus = new Button("+");
        plus.getStyleClass().add("qty-button");
        plus.setAccessibleText(String.format(strings.text("pos.qty.increase"), line.name()));
        plus.setOnAction(event -> change(line.itemId(), 1));

        HBox row = new HBox(8, text, spacer, minus, quantityLabel, plus);
        row.getStyleClass().add("cart-line");
        row.setAlignment(Pos.CENTER_LEFT);
        if (line.itemId().equals(selectedItemId)) {
            row.getStyleClass().add("selected-line");
        }
        row.setOnMouseClicked(event -> select(line.itemId()));
        return row;
    }

    private void addToCart(MenuItem item) {
        demo.adjust(item, 1);
        refreshCart();
    }

    private void change(String itemId, int delta) {
        demo.change(itemId, delta);
        quantityBuffer = "";
        refreshCart();
    }

    private void select(String itemId) {
        selectedItemId = itemId;
        quantityBuffer = "";
        refreshCart();
    }

    private void refreshCart() {
        List<DemoLine> lines = demo.cart();
        cartLines.getChildren().clear();
        if (lines.isEmpty()) {
            selectedItemId = null;
            cartLines.getChildren().add(cartEmpty);
        } else {
            for (DemoLine line : lines) {
                cartLines.getChildren().add(cartLine(line));
            }
            if (lines.stream().noneMatch(line -> line.itemId().equals(selectedItemId))) {
                selectedItemId = null;
            }
        }
        totalValue.setText(strings.money(demo.cartTotalPaisa()));
        saveButton.setDisable(lines.isEmpty() || saving.get());
    }

    /** Money is formatted per language, so a switch has to re-render it. */
    private void relabel() {
        if (shownCategory != null) {
            showCategory(shownCategory);
        }
        refreshCart();
    }

    // --- saving ---------------------------------------------------------------

    private void save() {
        if (saving.get() || demo.cart().isEmpty()) {
            return;
        }
        setSaving(true);
        worker.submit(() -> {
            try {
                CashSession session = cash.currentSession().orElse(null);
                Platform.runLater(() -> {
                    if (session == null) {
                        setSaving(false);
                        askOpenSession();
                    } else {
                        submitSave(session);
                    }
                });
            } catch (RuntimeException failure) {
                Platform.runLater(() -> {
                    setSaving(false);
                    report(failure);
                });
            }
        });
    }

    /** No open session: open one with the typed float, then continue the save. */
    private void askOpenSession() {
        TextField floatField = new TextField();
        floatField.getStyleClass().add("text-field");
        Label floatLabel = new Label(strings.text("cash.openingFloat"));
        floatLabel.setLabelFor(floatField);
        floatField.setAccessibleText(floatLabel.getText());
        VBox content = new VBox(8,
                new Label(strings.text("cash.open.hint")),
                floatLabel,
                floatField);
        content.setPadding(new Insets(12));

        ButtonType save = new ButtonType(strings.text("menu.save"), ButtonBar.ButtonData.OK_DONE);
        Dialog<String> dialog = dialog("cash.open.title", save, content);
        dialog.setResultConverter(chosen -> chosen == save ? floatField.getText() : null);
        Platform.runLater(floatField::requestFocus);

        dialog.showAndWait().ifPresent(text -> {
            Long paisa = parseFloat(text);
            if (paisa == null) {
                return;
            }
            setSaving(true);
            worker.submit(() -> {
                try {
                    CashSession session = cash.open(paisa);
                    Platform.runLater(() -> submitSave(session));
                } catch (RuntimeException failure) {
                    Platform.runLater(() -> {
                        setSaving(false);
                        report(failure);
                    });
                }
            });
        });
    }

    private void submitSave(CashSession session) {
        DemoPayment chosen = payment;
        worker.submit(() -> {
            try {
                DemoOrder order = demo.save(session.id(), chosen);
                Platform.runLater(() -> {
                    setSaving(false);
                    refreshCart();
                    showToken(order);
                });
            } catch (RuntimeException failure) {
                Platform.runLater(() -> {
                    setSaving(false);
                    report(failure);
                });
            }
        });
    }

    private void showToken(DemoOrder order) {
        tokenValue.setText(order.tokenLabel());
        lastToken.setText(String.format(strings.text("pos.lastToken"), order.tokenLabel()));
        lastToken.setVisible(true);
        lastToken.setManaged(true);

        tokenLayer.setOpacity(1);
        tokenLayer.setVisible(true);
        tokenLayer.setManaged(true);
        Motion.popIn(tokenCard);

        PauseTransition hide = new PauseTransition(Duration.seconds(2));
        hide.setOnFinished(event -> Motion.fadeOut(tokenLayer, () -> {
            tokenLayer.setOpacity(1);
            tokenLayer.setVisible(false);
            tokenLayer.setManaged(false);
        }));
        hide.play();
    }

    private void setSaving(boolean value) {
        saving.set(value);
        saveButton.setDisable(value || demo.cart().isEmpty());
    }

    // --- keyboard -------------------------------------------------------------

    /** Ctrl+Enter from the shell. */
    public void saveFromKeyboard() {
        save();
    }

    /** F1-F5 from the shell. */
    public void selectPayment(DemoPayment mode) {
        for (Toggle toggle : paymentGroup.getToggles()) {
            if (toggle.getUserData() == mode) {
                toggle.setSelected(true);
                return;
            }
        }
    }

    /**
     * Digits, backspace and Esc while the POS is on screen. With a cart line
     * selected, digits build its quantity; with nothing selected, 1-9 quick-add the
     * first nine available items of the active category.
     */
    public void handleKey(KeyEvent event) {
        switch (event.getCode()) {
            case ESCAPE -> {
                if (selectedItemId != null) {
                    select(null);
                    event.consume();
                } else if (!demo.cart().isEmpty()) {
                    askClearCart();
                    event.consume();
                }
            }
            case BACK_SPACE -> {
                if (selectedItemId != null && !quantityBuffer.isEmpty()) {
                    quantityBuffer = quantityBuffer.substring(0, quantityBuffer.length() - 1);
                    if (!quantityBuffer.isEmpty()) {
                        demo.setQuantity(selectedItemId, Integer.parseInt(quantityBuffer));
                    }
                    refreshCart();
                    event.consume();
                }
            }
            default -> {
                String typed = event.getText();
                if (typed == null || typed.length() != 1 || !Character.isDigit(typed.charAt(0))) {
                    return;
                }
                if (selectedItemId != null) {
                    typeQuantity(typed);
                } else {
                    quickAdd(typed.charAt(0) - '1');
                }
                event.consume();
            }
        }
    }

    private void typeQuantity(String digit) {
        String next = quantityBuffer + digit;
        if (next.length() > 3) {
            next = digit;
        }
        quantityBuffer = next;
        int quantity = Math.min(Integer.parseInt(quantityBuffer), 99);
        demo.setQuantity(selectedItemId, quantity);
        if (quantity == 0) {
            selectedItemId = null;
        }
        refreshCart();
    }

    private void quickAdd(int index) {
        if (shownCategory == null) {
            return;
        }
        List<MenuItem> sellable = sellableItemsOf(shownCategory);
        if (index >= 0 && index < Math.min(9, sellable.size())) {
            addToCart(sellable.get(index));
        }
    }

    private void askClearCart() {
        Alert alert = Dialogs.alert(Alert.AlertType.CONFIRMATION, owner(),
                strings.text("pos.clear.title"), strings.text("pos.clear.header"));
        ButtonType yes = new ButtonType(strings.text("menu.yes"), ButtonBar.ButtonData.OK_DONE);
        ButtonType no = new ButtonType(strings.text("menu.no"), ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(yes, no);
        Dialogs.styleButton(alert.getDialogPane(), yes, "action-danger");
        if (alert.showAndWait().filter(chosen -> chosen == yes).isPresent()) {
            demo.clearCart();
            quantityBuffer = "";
            refreshCart();
        }
    }

    // --- helpers --------------------------------------------------------------

    private Long parseFloat(String text) {
        try {
            long paisa = Money.parsePaisa(text.isBlank() ? "0" : text);
            if (paisa >= 0) {
                return paisa;
            }
        } catch (ArithmeticException | NumberFormatException invalid) {
            // fall through to the message
        }
        Dialogs.alert(Alert.AlertType.ERROR, owner(), strings.text("cash.error.title"),
                strings.text("cash.error.floatInvalid")).showAndWait();
        return null;
    }

    private Dialog<String> dialog(String titleKey, ButtonType save, Node content) {
        return Dialogs.form(owner(), strings.text(titleKey), content, save,
                Dialogs.cancel(strings.text("menu.cancel")), "action-primary");
    }

    private Window owner() {
        return getScene() == null ? null : getScene().getWindow();
    }

    private void report(RuntimeException failure) {
        String key = failure instanceof CashException cashFailure
                ? switch (cashFailure.reason()) {
                    case FLOAT_INVALID -> "cash.error.floatInvalid";
                    case COUNT_INVALID -> "cash.error.countInvalid";
                    case ALREADY_OPEN -> "cash.error.alreadyOpen";
                    case NOT_FOUND -> "cash.error.notFound";
                    case ALREADY_CLOSED -> "cash.error.alreadyClosed";
                }
                : "pos.error.save";
        Platform.runLater(() -> Dialogs.alert(Alert.AlertType.ERROR, owner(),
                strings.text("pos.error.title"), strings.text(key)).showAndWait());
    }

    private Label boundLabel(String key, String styleClass) {
        Label label = new Label();
        label.textProperty().bind(strings.bind(key));
        label.getStyleClass().add(styleClass);
        return label;
    }
}
