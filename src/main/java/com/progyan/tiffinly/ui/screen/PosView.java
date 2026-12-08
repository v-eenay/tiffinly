package com.progyan.tiffinly.ui.screen;

import com.progyan.tiffinly.menu.Category;
import com.progyan.tiffinly.menu.MenuItem;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.ui.i18n.Strings;
import javafx.application.Platform;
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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Point of sale: category tabs and the item grid on the left, the current order
 * and its total on the right.
 *
 * <p>The catalog comes from {@link MenuService} off the FX thread: only
 * available, unarchived categories get a tab, and an unavailable item stays
 * visible but disabled so it cannot be added. Prices are shown as stored; no
 * business rule lives here. The cart is screen state only, {@code Save} stays
 * disabled until the orders feature exists, and no cart survives navigation or
 * restart.
 */
public final class PosView extends BorderPane {

    private static final String[] PAYMENT_KEYS =
            {"pay.unpaid", "pay.cash", "pay.fonepay", "pay.esewa", "pay.khalti"};

    private final Strings strings;
    private final MenuService menu;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "pos-screen");
        thread.setDaemon(true);
        return thread;
    });

    private final HBox categoryBar = new HBox();
    private final TilePane itemGrid = new TilePane();
    private final Map<MenuItem, Integer> quantities = new LinkedHashMap<>();
    private final VBox cartLines = new VBox();
    private final Label emptyHint = new Label();
    private final Label totalValue = new Label();

    private List<MenuItem> items = List.of();
    private Category shownCategory;

    public PosView(Strings strings, MenuService menu) {
        this.strings = strings;
        this.menu = menu;

        getStyleClass().add("pos");
        setTop(header());
        setCenter(body());
        strings.localeProperty().addListener((observable, previous, current) -> relabel());
        refreshCart();
        load();
    }

    private Node header() {
        HBox header = new HBox(10);
        header.getStyleClass().add("view-header");
        header.setAlignment(Pos.CENTER_LEFT);
        header.getChildren().add(boundLabel("nav.pos", "view-title"));
        return header;
    }

    private Node body() {
        VBox items = new VBox(10, categoryBar, itemScroll());
        HBox.setHgrow(items, Priority.ALWAYS);

        HBox body = new HBox(16, items, cartPane());
        return body;
    }

    private Node itemScroll() {
        itemGrid.setHgap(10);
        itemGrid.setVgap(10);
        itemGrid.setPrefColumns(4);
        itemGrid.setPrefTileWidth(136);
        itemGrid.setPrefTileHeight(78);

        ScrollPane scroll = new ScrollPane(itemGrid);
        scroll.getStyleClass().add("item-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        return scroll;
    }

    // --- catalog --------------------------------------------------------------

    private void load() {
        worker.submit(() -> {
            try {
                List<Category> categories = menu.categories(false).stream()
                        .filter(Category::available)
                        .toList();
                List<MenuItem> sellable = menu.items(false);
                Platform.runLater(() -> render(categories, sellable));
            } catch (RuntimeException failure) {
                Platform.runLater(this::showLoadFailure);
            }
        });
    }

    private void render(List<Category> categories, List<MenuItem> sellable) {
        String shownId = shownCategory == null ? null : shownCategory.id();
        items = sellable;

        ToggleGroup group = new ToggleGroup();
        List<ToggleButton> tabs = new ArrayList<>();
        categoryBar.getChildren().clear();
        for (Category category : categories) {
            ToggleButton tab = new ToggleButton(category.name());
            tab.getStyleClass().add("category-button");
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
            itemGrid.getChildren().setAll(hint("pos.menu.empty"));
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
        shownCategory = null;
        categoryBar.getChildren().clear();
        itemGrid.getChildren().setAll(hint("pos.load.failed"));
    }

    private void showCategory(Category category) {
        shownCategory = category;
        List<Node> cards = items.stream()
                .filter(item -> item.categoryId().equals(category.id()))
                .map(this::itemButton)
                .toList();
        if (cards.isEmpty()) {
            itemGrid.getChildren().setAll(hint("pos.items.empty"));
        } else {
            itemGrid.getChildren().setAll(cards);
        }
    }

    private Node itemButton(MenuItem item) {
        Label name = new Label(item.name());
        name.getStyleClass().add("item-name");
        name.setWrapText(true);
        Label price = new Label(strings.money(item.pricePaisa()));
        price.getStyleClass().add("item-price");

        Button button = new Button();
        button.setGraphic(new VBox(4, name, price));
        button.getStyleClass().add("item-button");
        button.setDisable(!item.available());
        button.setOnAction(event -> adjust(item, 1));
        return button;
    }

    // --- cart -----------------------------------------------------------------

    private Node cartPane() {
        Label heading = boundLabel("pos.cart", "section-title");

        emptyHint.textProperty().bind(strings.bind("pos.cart.empty"));
        emptyHint.getStyleClass().add("hint");
        emptyHint.setWrapText(true);

        cartLines.getStyleClass().add("cart-lines");

        ScrollPane lines = new ScrollPane(cartLines);
        lines.setFitToWidth(true);
        lines.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(lines, Priority.ALWAYS);

        Label totalLabel = boundLabel("pos.total", "total-label");
        totalValue.getStyleClass().add("total-value");
        Region totalSpacer = new Region();
        HBox.setHgrow(totalSpacer, Priority.ALWAYS);
        HBox totalRow = new HBox(totalLabel, totalSpacer, totalValue);
        totalRow.setAlignment(Pos.CENTER_LEFT);

        Button save = new Button();
        save.textProperty().bind(strings.bind("pos.save"));
        save.getStyleClass().add("save-button");
        save.setMaxWidth(Double.MAX_VALUE);
        save.setDisable(true);

        Label saveHint = boundLabel("pos.save.hint", "hint");
        saveHint.setWrapText(true);

        VBox cart = new VBox(10, heading, lines, totalRow, paymentBar(), save, saveHint);
        cart.getStyleClass().addAll("surface", "cart");
        cart.setPrefWidth(340);
        cart.setMinWidth(320);
        return cart;
    }

    private Node paymentBar() {
        FlowPane bar = new FlowPane();
        bar.getStyleClass().add("pay-bar");

        ToggleGroup group = new ToggleGroup();
        ToggleButton cash = null;
        for (String key : PAYMENT_KEYS) {
            ToggleButton button = new ToggleButton();
            button.textProperty().bind(strings.bind(key));
            button.getStyleClass().add("pay-button");
            button.setToggleGroup(group);
            if (key.equals("pay.cash")) {
                cash = button;
            }
            bar.getChildren().add(button);
        }
        // Cash is the default payment mode until settings exist.
        group.selectToggle(cash);
        return bar;
    }

    private Node cartLine(MenuItem item, int quantity) {
        Label name = new Label(item.name());
        name.getStyleClass().add("item-name");
        name.setWrapText(true);
        Label lineTotal = new Label(strings.money(item.pricePaisa() * quantity));
        lineTotal.getStyleClass().add("hint");

        VBox text = new VBox(2, name, lineTotal);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button minus = new Button("\u2212");
        minus.getStyleClass().add("qty-button");
        minus.setOnAction(event -> adjust(item, -1));

        Label quantityLabel = new Label(Integer.toString(quantity));
        quantityLabel.getStyleClass().add("qty-value");

        Button plus = new Button("+");
        plus.getStyleClass().add("qty-button");
        plus.setOnAction(event -> adjust(item, 1));

        HBox line = new HBox(8, text, spacer, minus, quantityLabel, plus);
        line.getStyleClass().add("cart-line");
        line.setAlignment(Pos.CENTER_LEFT);
        return line;
    }

    private void adjust(MenuItem item, int delta) {
        int next = quantities.getOrDefault(item, 0) + delta;
        if (next <= 0) {
            quantities.remove(item);
        } else {
            quantities.put(item, next);
        }
        refreshCart();
    }

    private void refreshCart() {
        cartLines.getChildren().clear();
        if (quantities.isEmpty()) {
            cartLines.getChildren().add(emptyHint);
        } else {
            quantities.forEach((item, quantity) -> cartLines.getChildren().add(cartLine(item, quantity)));
        }
        totalValue.setText(strings.money(totalPaisa()));
    }

    /** Money is formatted per language, so a switch has to re-render it. */
    private void relabel() {
        if (shownCategory != null) {
            showCategory(shownCategory);
        }
        refreshCart();
    }

    private long totalPaisa() {
        return quantities.entrySet().stream()
                .mapToLong(entry -> entry.getKey().pricePaisa() * entry.getValue())
                .sum();
    }

    // --- helpers --------------------------------------------------------------

    private Label hint(String key) {
        Label label = boundLabel(key, "hint");
        label.setWrapText(true);
        return label;
    }

    private Label boundLabel(String key, String styleClass) {
        Label label = new Label();
        label.textProperty().bind(strings.bind(key));
        label.getStyleClass().add(styleClass);
        return label;
    }
}
