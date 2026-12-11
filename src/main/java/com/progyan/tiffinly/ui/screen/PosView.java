package com.progyan.tiffinly.ui.screen;

import com.progyan.tiffinly.cash.CashException;
import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.cash.CashSession;
import com.progyan.tiffinly.menu.Category;
import com.progyan.tiffinly.menu.MenuItem;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderCommand;
import com.progyan.tiffinly.orders.OrderException;
import com.progyan.tiffinly.orders.OrderLineRequest;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.settings.PaymentMode;
import com.progyan.tiffinly.ui.CartLine;
import com.progyan.tiffinly.ui.CartModel;
import com.progyan.tiffinly.ui.PaymentChoice;
import com.progyan.tiffinly.ui.component.Dialogs;
import com.progyan.tiffinly.ui.component.EmptyState;
import com.progyan.tiffinly.ui.component.Skeleton;
import com.progyan.tiffinly.ui.format.Money;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.icons.Icon;
import com.progyan.tiffinly.ui.motion.Motion;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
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
 * disabled. Saving requires a real open cash session; one call to {@link OrderService}
 * writes the order and, when a method is picked, its full payment in one transaction.
 * The cart is UI state and stays on screen when that call fails, so a short reason
 * never costs the cashier the order.
 *
 * <p>Keyboard: {@code Ctrl+Enter} saves, {@code F1}-{@code F5} pick a payment mode,
 * {@code Esc} deselects a line or clears the cart, and digits either build the
 * selected line's quantity or quick-add one of the first nine items.
 */
public final class PosView extends BorderPane implements ShownView {

    private static final double GRID_GAP = 10;
    private static final double MIN_TILE_WIDTH = 132;
    private static final int MAX_COLUMNS = 6;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final Strings strings;
    private final MenuService menu;
    private final CashService cash;
    private final OrderService orders;
    private final CartModel cart = new CartModel();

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
    private final Label contextLine = new Label();
    private final Label lastToken = new Label();
    private final Label errorLabel = new Label();
    private final Button saveButton = new Button();
    private final ToggleGroup paymentGroup = new ToggleGroup();
    private final StackPane tokenLayer = new StackPane();
    private final Label tokenValue = new Label();
    private VBox tokenCard;

    private List<MenuItem> items = List.of();
    private Category shownCategory;
    private PaymentChoice payment;
    private String selectedItemId;
    private String quantityBuffer = "";
    private String errorKey;
    private CashSession contextSession;
    private String contextOperator;
    private final BooleanProperty saving = new SimpleBooleanProperty(false);

    public PosView(Strings strings, MenuService menu, CashService cash, OrderService orders,
                   PaymentMode defaultPayment) {
        this.strings = strings;
        this.menu = menu;
        this.cash = cash;
        this.orders = orders;
        this.payment = PaymentChoice.of(defaultPayment);
        this.cartEmpty = new EmptyState(strings, Icon.CART,
                "pos.cart.emptyTitle", "pos.cart.empty");

        getStyleClass().add("pos");
        setTop(header());
        setCenter(new StackPane(body(), tokenOverlay()));
        strings.localeProperty().addListener((observable, previous, current) -> relabel());
        refreshCart();
        load();
        loadContext();
    }

    /**
     * The context line: business date, session state and operator, so a cashier can
     * read the four counter facts without opening Cash.
     */
    private Node header() {
        Label title = boundLabel("nav.pos", "view-title");
        contextLine.getStyleClass().addAll("view-subtitle", "pos-context");
        contextLine.setVisible(false);
        contextLine.setManaged(false);

        VBox heading = new VBox(2, title, contextLine);
        HBox header = new HBox(10, heading);
        header.getStyleClass().add("view-header");
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    /** Reads the open session and the operator off the FX thread. */
    private void loadContext() {
        worker.submit(() -> {
            CashSession session = null;
            String operator = null;
            try {
                session = cash.currentSession().orElse(null);
                operator = cash.operatorName();
            } catch (RuntimeException unavailable) {
                // A context line is a convenience; the screen still sells without it.
                session = null;
            }
            CashSession loadedSession = session;
            String loadedOperator = operator;
            Platform.runLater(() -> showContext(loadedSession, loadedOperator));
        });
    }

    /** The shell calls this when the screen is shown, so a Menu edit shows at once. */
    @Override
    public void onShown() {
        loadCatalogue(false);
        loadContext();
    }

    /** The shell calls this when the screen is shown, so a session closed in Cash shows. */
    public void refreshContext() {
        loadContext();
    }

    private void showContext(CashSession session, String operator) {
        contextSession = session;
        contextOperator = operator;
        List<String> parts = new ArrayList<>();
        if (session == null) {
            parts.add(strings.text("pos.context.sessionNone"));
        } else {
            parts.add(String.format(strings.text("pos.context.date"), session.businessDate()));
            parts.add(String.format(strings.text("pos.context.sessionOpen"),
                    timeOf(session.openedAt())));
        }
        if (operator != null && !operator.isBlank()) {
            parts.add(String.format(strings.text("pos.context.operator"), operator));
        }
        contextLine.setText(String.join(" \u00B7 ", parts));
        contextLine.setVisible(true);
        contextLine.setManaged(true);
    }

    private static String timeOf(String openedAt) {
        try {
            return OffsetDateTime.parse(openedAt).format(TIME);
        } catch (RuntimeException unexpected) {
            return openedAt;
        }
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
        loadCatalogue(true);
    }

    /** The first read shows the skeleton; a later read only swaps the tiles. */
    private void loadCatalogue(boolean first) {
        if (first) {
            showSkeleton(true);
        }
        worker.submit(() -> {
            try {
                List<Category> categories = menu.categories(false).stream()
                        .filter(Category::available)
                        .toList();
                List<MenuItem> sellable = menu.items(false);
                Platform.runLater(() -> render(categories, sellable));
            } catch (RuntimeException failure) {
                Platform.runLater(() -> {
                    if (first) {
                        showLoadFailure();
                    } else {
                        showError("pos.load.failed");
                    }
                });
            }
        });
    }

    private void render(List<Category> categories, List<MenuItem> sellable) {
        showSkeleton(false);
        String shownId = shownCategory == null ? null : shownCategory.id();
        items = sellable;
        dropGoneCartLines(sellable);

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

    /** A menu edit can take an item out of the cart; the rest of the order stays. */
    private void dropGoneCartLines(List<MenuItem> sellable) {
        List<CartLine> gone = cart.lines().stream()
                .filter(line -> sellable.stream()
                        .noneMatch(item -> item.id().equals(line.itemId())))
                .toList();
        if (gone.isEmpty()) {
            return;
        }
        gone.forEach(line -> cart.setQuantity(line.itemId(), 0));
        refreshCart();
        showError("pos.cart.changed");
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

        errorLabel.getStyleClass().add("error-text");
        errorLabel.setWrapText(true);
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);

        Label saveHint = boundLabel("pos.save.hint", "hint");
        saveHint.setWrapText(true);

        Label shortcuts = boundLabel("pos.shortcuts", "hint");
        shortcuts.setWrapText(true);

        VBox cart = new VBox(10,
                cartHead, lines, totalRow, paymentBar(), errorLabel, saveButton, shortcuts, saveHint);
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

        PaymentChoice[] choices = PaymentChoice.values();
        for (int index = 0; index < choices.length; index++) {
            PaymentChoice choice = choices[index];
            ToggleButton button = new ToggleButton();
            button.textProperty().bind(strings.bind(choice.labelKey()));
            button.getStyleClass().add("pay-button");
            button.setUserData(choice);
            button.setToggleGroup(paymentGroup);
            Label key = new Label("F" + (index + 1));
            key.getStyleClass().add("shortcut");
            button.setGraphic(key);
            button.setContentDisplay(ContentDisplay.LEFT);
            button.setGraphicTextGap(6);
            if (choice == payment) {
                button.setSelected(true);
            }
            bar.getChildren().add(button);
        }
        paymentGroup.selectedToggleProperty().addListener((observable, previous, selected) -> {
            if (selected == null) {
                paymentGroup.selectToggle(previous);
            } else {
                payment = (PaymentChoice) selected.getUserData();
            }
        });
        return bar;
    }

    private Node cartLine(CartLine line) {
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
        cart.add(item);
        clearError();
        refreshCart();
    }

    private void change(String itemId, int delta) {
        cart.change(itemId, delta);
        quantityBuffer = "";
        refreshCart();
    }

    private void select(String itemId) {
        selectedItemId = itemId;
        quantityBuffer = "";
        refreshCart();
    }

    private void refreshCart() {
        List<CartLine> lines = cart.lines();
        cartLines.getChildren().clear();
        if (lines.isEmpty()) {
            selectedItemId = null;
            cartLines.getChildren().add(cartEmpty);
        } else {
            for (CartLine line : lines) {
                cartLines.getChildren().add(cartLine(line));
            }
            if (lines.stream().noneMatch(line -> line.itemId().equals(selectedItemId))) {
                selectedItemId = null;
            }
        }
        totalValue.setText(strings.money(cart.totalPaisa()));
        saveButton.setDisable(lines.isEmpty() || saving.get());
    }

    /** Money is formatted per language, so a switch has to re-render it. */
    private void relabel() {
        if (shownCategory != null) {
            showCategory(shownCategory);
        }
        if (errorKey != null) {
            errorLabel.setText(strings.text(errorKey));
        }
        if (contextLine.isVisible()) {
            showContext(contextSession, contextOperator);
        }
        refreshCart();
    }

    // --- saving ---------------------------------------------------------------

    private void save() {
        if (saving.get() || cart.isEmpty()) {
            return;
        }
        // A snapshot on the FX thread: the worker must not read the live cart.
        List<CartLine> lines = cart.lines();
        PaymentChoice chosen = payment;
        clearError();
        setSaving(true);
        worker.submit(() -> {
            try {
                CashSession session = cash.currentSession().orElse(null);
                Platform.runLater(() -> {
                    if (session == null) {
                        setSaving(false);
                        askOpenSession(lines, chosen);
                    } else {
                        submitSave(lines, chosen);
                    }
                });
            } catch (RuntimeException failure) {
                Platform.runLater(() -> {
                    setSaving(false);
                    showError("pos.error.save");
                });
            }
        });
    }

    /** No open session: open one with the typed float, then continue the save. */
    private void askOpenSession(List<CartLine> lines, PaymentChoice chosen) {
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
        dialog.setResultConverter(chosenButton -> chosenButton == save ? floatField.getText() : null);
        Platform.runLater(floatField::requestFocus);

        dialog.showAndWait().ifPresent(text -> {
            Long paisa = parseFloat(text);
            if (paisa == null) {
                return;
            }
            setSaving(true);
            worker.submit(() -> {
                try {
                    cash.open(paisa);
                    loadContext();
                    Platform.runLater(() -> submitSave(lines, chosen));
                } catch (RuntimeException failure) {
                    Platform.runLater(() -> {
                        setSaving(false);
                        showError(errorKeyFor(failure));
                    });
                }
            });
        });
    }

    private void submitSave(List<CartLine> lines, PaymentChoice chosen) {
        worker.submit(() -> {
            try {
                // One call, one transaction: the order and its payment commit together.
                Order order = orders.createOrder(new OrderCommand(
                        lines.stream()
                                .map(line -> new OrderLineRequest(line.itemId(), line.quantity()))
                                .toList(),
                        null, chosen.method(), null));
                Platform.runLater(() -> finishSave(order));
            } catch (RuntimeException failure) {
                Platform.runLater(() -> {
                    // Nothing committed: keep the cart for a corrected retry.
                    setSaving(false);
                    showError(errorKeyFor(failure));
                });
            }
        });
    }

    /** The order is committed, so the cart is cleared and the token shown. */
    private void finishSave(Order order) {
        setSaving(false);
        cart.clear();
        refreshCart();
        showToken(order);
    }

    private void showToken(Order order) {
        String label = tokenLabel(order.tokenNo());
        tokenValue.setText(label);
        lastToken.setText(String.format(strings.text("pos.lastToken"), label));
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

    /** At least three digits, as the token rule requires. */
    private static String tokenLabel(int tokenNo) {
        return "%03d".formatted(tokenNo);
    }

    private void setSaving(boolean value) {
        saving.set(value);
        saveButton.setDisable(value || cart.isEmpty());
    }

    // --- keyboard -------------------------------------------------------------

    /** Ctrl+Enter from the shell. */
    public void saveFromKeyboard() {
        save();
    }

    /** F1-F5 from the shell. */
    public void selectPayment(PaymentChoice choice) {
        for (Toggle toggle : paymentGroup.getToggles()) {
            if (toggle.getUserData() == choice) {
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
                } else if (!cart.isEmpty()) {
                    askClearCart();
                    event.consume();
                }
            }
            case BACK_SPACE -> {
                if (selectedItemId != null && !quantityBuffer.isEmpty()) {
                    quantityBuffer = quantityBuffer.substring(0, quantityBuffer.length() - 1);
                    if (!quantityBuffer.isEmpty()) {
                        cart.setQuantity(selectedItemId, Integer.parseInt(quantityBuffer));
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
        cart.setQuantity(selectedItemId, quantity);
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
            cart.clear();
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
        showError("cash.error.floatInvalid");
        return null;
    }

    /** A short reason under the cart; the cart and the save action stay usable. */
    private void showError(String key) {
        errorKey = key;
        errorLabel.setText(strings.text(key));
        errorLabel.setVisible(true);
        errorLabel.setManaged(true);
    }

    private void clearError() {
        errorKey = null;
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
    }

    private static String errorKeyFor(RuntimeException failure) {
        if (failure instanceof CashException) {
            return "pos.error.session";
        }
        if (failure instanceof OrderException orderFailure
                && orderFailure.reason() == OrderException.Reason.SESSION_REQUIRED) {
            return "pos.error.session";
        }
        return "pos.error.save";
    }

    private Dialog<String> dialog(String titleKey, ButtonType save, Node content) {
        return Dialogs.form(owner(), strings.text(titleKey), content, save,
                Dialogs.cancel(strings.text("menu.cancel")), "action-primary");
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
