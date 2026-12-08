package com.progyan.tiffinly.ui.screen;

import com.progyan.tiffinly.menu.Category;
import com.progyan.tiffinly.menu.MenuException;
import com.progyan.tiffinly.menu.MenuItem;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.ui.i18n.Strings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Function;
import javafx.application.Platform;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.cell.CheckBoxTableCell;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Menu management: categories on the left, the selected category's items on the
 * right.
 *
 * <p>Service calls run on a background thread and results are rendered on the FX
 * thread. Archived rows are hidden unless "Show archived" is ticked, where they
 * stay reachable so archiving is reversible. No business rule lives here; the
 * service rejects invalid names and prices and this screen reports the reason.
 */
public final class MenuView extends BorderPane {

    private final Strings strings;
    private final MenuService menu;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "menu-screen");
        thread.setDaemon(true);
        return thread;
    });

    private final CheckBox showArchived = new CheckBox();
    private final TableView<Category> categoryTable = new TableView<>();
    private final TableView<MenuItem> itemTable = new TableView<>();
    private final Button categoryAvailable = new Button();
    private final Button itemAvailable = new Button();
    private final Button archiveCategoryButton = new Button();
    private final Button unarchiveCategoryButton = new Button();
    private final Button archiveItemButton = new Button();
    private final Button unarchiveItemButton = new Button();

    private List<Category> loadedCategories = List.of();
    private List<MenuItem> loadedItems = List.of();

    public MenuView(Strings strings, MenuService menu) {
        this.strings = strings;
        this.menu = menu;

        getStyleClass().add("menu");
        setTop(header());
        setCenter(body());

        strings.localeProperty().addListener((observable, previous, current) -> load());
        load();
    }

    private Node header() {
        Label title = new Label();
        title.textProperty().bind(strings.bind("nav.menu"));
        title.getStyleClass().add("view-title");

        showArchived.textProperty().bind(strings.bind("menu.showArchived"));
        showArchived.selectedProperty().addListener((observable, previous, selected) -> load());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox header = new HBox(10, title, spacer, showArchived);
        header.getStyleClass().add("view-header");
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private Node body() {
        VBox categories = categoryPane();
        VBox items = itemPane();
        HBox.setHgrow(items, Priority.ALWAYS);
        HBox body = new HBox(16, categories, items);
        return body;
    }

    private VBox categoryPane() {
        categoryTable.getStyleClass().add("category-table");
        categoryTable.getColumns().setAll(List.of(
                textColumn("menu.name", Category::name),
                flagColumn("menu.available", Category::available),
                flagColumn("menu.archived", Category::archived)));
        categoryTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        categoryTable.setPlaceholder(placeholder("menu.emptyCategories"));
        categoryTable.getSelectionModel().selectedItemProperty()
                .addListener((observable, previous, selected) -> {
                    showItemsOf(selected);
                    updateActions();
                });
        VBox.setVgrow(categoryTable, Priority.ALWAYS);

        Button renameCategory = needsSelection("menu.renameCategory", this::renameCategory,
                categoryTable.getSelectionModel().selectedItemProperty().isNull());
        Button moveCategoryUp = needsSelection("menu.moveUp", () -> moveCategory(-1),
                categoryTable.getSelectionModel().selectedItemProperty().isNull());
        Button moveCategoryDown = needsSelection("menu.moveDown", () -> moveCategory(1),
                categoryTable.getSelectionModel().selectedItemProperty().isNull());

        FlowPane firstRow = new FlowPane(6, 6,
                button("menu.newCategory", this::createCategory),
                renameCategory, moveCategoryUp, moveCategoryDown);

        categoryAvailable.setOnAction(event -> toggleCategoryAvailable());
        archiveCategoryButton.textProperty().bind(strings.bind("menu.archive"));
        archiveCategoryButton.setOnAction(event -> archiveCategory());
        unarchiveCategoryButton.textProperty().bind(strings.bind("menu.unarchive"));
        unarchiveCategoryButton.setOnAction(event -> unarchiveCategory());

        FlowPane secondRow = new FlowPane(6, 6,
                categoryAvailable, archiveCategoryButton, unarchiveCategoryButton);

        VBox pane = new VBox(10, sectionTitle("menu.categories"), categoryTable, firstRow, secondRow);
        pane.getStyleClass().addAll("surface", "menu-pane");
        pane.setPrefWidth(360);
        pane.setMinWidth(300);
        return pane;
    }

    private VBox itemPane() {
        itemTable.getStyleClass().add("item-table");
        itemTable.getColumns().setAll(List.of(
                textColumn("menu.name", MenuItem::name),
                textColumn("menu.price", item -> strings.money(item.pricePaisa())),
                flagColumn("menu.available", MenuItem::available),
                flagColumn("menu.archived", MenuItem::archived)));
        itemTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        itemTable.setPlaceholder(placeholder("menu.emptyItems"));
        itemTable.getSelectionModel().selectedItemProperty()
                .addListener((observable, previous, selected) -> updateActions());
        VBox.setVgrow(itemTable, Priority.ALWAYS);

        BooleanBinding noItemSelected =
                itemTable.getSelectionModel().selectedItemProperty().isNull();
        Button editItem = needsSelection("menu.editItem", this::editItem, noItemSelected);
        Button moveItemUp = needsSelection("menu.moveUp", () -> moveItem(-1), noItemSelected);
        Button moveItemDown = needsSelection("menu.moveDown", () -> moveItem(1), noItemSelected);

        FlowPane firstRow = new FlowPane(6, 6,
                needsSelection("menu.newItem", this::createItem,
                        categoryTable.getSelectionModel().selectedItemProperty().isNull()),
                editItem, moveItemUp, moveItemDown);

        itemAvailable.setOnAction(event -> toggleItemAvailable());
        archiveItemButton.textProperty().bind(strings.bind("menu.archive"));
        archiveItemButton.setOnAction(event -> archiveItem());
        unarchiveItemButton.textProperty().bind(strings.bind("menu.unarchive"));
        unarchiveItemButton.setOnAction(event -> unarchiveItem());

        FlowPane secondRow = new FlowPane(6, 6, itemAvailable, archiveItemButton, unarchiveItemButton);

        VBox pane = new VBox(10, sectionTitle("menu.items"), itemTable, firstRow, secondRow);
        pane.getStyleClass().addAll("surface", "menu-pane");
        return pane;
    }

    // --- data -----------------------------------------------------------------

    private void load() {
        boolean includeArchived = showArchived.isSelected();
        worker.submit(() -> {
            try {
                List<Category> categories = menu.categories(includeArchived);
                List<MenuItem> items = menu.items(includeArchived);
                Platform.runLater(() -> render(categories, items));
            } catch (RuntimeException failure) {
                report(failure, "menu.error.load");
            }
        });
    }

    private void render(List<Category> categories, List<MenuItem> items) {
        Category selected = selectedCategory();
        String selectedId = selected == null ? null : selected.id();
        loadedCategories = categories;
        loadedItems = items;

        categoryTable.getItems().setAll(categories);
        if (selectedId != null) {
            categories.stream()
                    .filter(category -> category.id().equals(selectedId))
                    .findFirst()
                    .ifPresent(categoryTable.getSelectionModel()::select);
        }
        if (categoryTable.getSelectionModel().isEmpty() && !categories.isEmpty()) {
            categoryTable.getSelectionModel().selectFirst();
        }
        showItemsOf(selectedCategory());
        updateActions();
    }

    private void showItemsOf(Category category) {
        if (category == null) {
            itemTable.getItems().clear();
            return;
        }
        itemTable.getItems().setAll(loadedItems.stream()
                .filter(item -> item.categoryId().equals(category.id()))
                .toList());
    }

    private void updateActions() {
        Category category = selectedCategory();
        boolean categoryMissing = category == null;
        categoryAvailable.setText(strings.text(
                category != null && category.available() ? "menu.markUnavailable" : "menu.markAvailable"));
        categoryAvailable.setDisable(categoryMissing);
        archiveCategoryButton.setDisable(categoryMissing || category.archived());
        unarchiveCategoryButton.setDisable(categoryMissing || !category.archived());

        MenuItem item = itemTable.getSelectionModel().getSelectedItem();
        boolean itemMissing = item == null;
        itemAvailable.setText(strings.text(
                item != null && item.available() ? "menu.markUnavailable" : "menu.markAvailable"));
        itemAvailable.setDisable(itemMissing);
        archiveItemButton.setDisable(itemMissing || item.archived());
        unarchiveItemButton.setDisable(itemMissing || !item.archived());
    }

    // --- category actions -----------------------------------------------------

    private void createCategory() {
        askName("menu.newCategoryTitle", "menu.categoryName", "")
                .ifPresent(name -> mutate(service -> service.createCategory(name)));
    }

    private void renameCategory() {
        Category category = selectedCategory();
        if (category == null) {
            return;
        }
        askName("menu.renameCategoryTitle", "menu.categoryName", category.name())
                .ifPresent(name -> mutate(service -> service.renameCategory(category.id(), name)));
    }

    private void toggleCategoryAvailable() {
        Category category = selectedCategory();
        if (category != null) {
            mutate(service -> service.setCategoryAvailable(category.id(), !category.available()));
        }
    }

    private void archiveCategory() {
        Category category = selectedCategory();
        if (category == null || !confirm("menu.confirmArchiveTitle", "menu.confirmArchiveHeader")) {
            return;
        }
        mutate(service -> service.archiveCategory(category.id()));
    }

    private void unarchiveCategory() {
        Category category = selectedCategory();
        if (category != null) {
            mutate(service -> service.unarchiveCategory(category.id()));
        }
    }

    private void moveCategory(int offset) {
        Category category = selectedCategory();
        if (category != null) {
            mutate(service -> service.moveCategory(category.id(), offset));
        }
    }

    // --- item actions ---------------------------------------------------------

    private void createItem() {
        Category category = selectedCategory();
        if (category == null) {
            return;
        }
        askItem("menu.newItemTitle", "", "")
                .ifPresent(input -> mutate(service ->
                        service.createItem(category.id(), input.name(), input.pricePaisa())));
    }

    private void editItem() {
        MenuItem item = itemTable.getSelectionModel().getSelectedItem();
        if (item == null) {
            return;
        }
        askItem("menu.editItemTitle", item.name(), BigDecimal.valueOf(item.pricePaisa(), 2).toPlainString())
                .ifPresent(input -> mutate(service ->
                        service.updateItem(item.id(), input.name(), input.pricePaisa())));
    }

    private void toggleItemAvailable() {
        MenuItem item = itemTable.getSelectionModel().getSelectedItem();
        if (item != null) {
            mutate(service -> service.setItemAvailable(item.id(), !item.available()));
        }
    }

    private void archiveItem() {
        MenuItem item = itemTable.getSelectionModel().getSelectedItem();
        if (item != null) {
            mutate(service -> service.archiveItem(item.id()));
        }
    }

    private void unarchiveItem() {
        MenuItem item = itemTable.getSelectionModel().getSelectedItem();
        if (item != null) {
            mutate(service -> service.unarchiveItem(item.id()));
        }
    }

    private void moveItem(int offset) {
        MenuItem item = itemTable.getSelectionModel().getSelectedItem();
        if (item != null) {
            mutate(service -> service.moveItem(item.id(), offset));
        }
    }

    // --- helpers --------------------------------------------------------------

    /** Run a write on the worker, then reload so the screen shows committed state. */
    private void mutate(Consumer<MenuService> action) {
        worker.submit(() -> {
            try {
                action.accept(menu);
                Platform.runLater(this::load);
            } catch (RuntimeException failure) {
                report(failure, null);
            }
        });
    }

    private void report(RuntimeException failure, String fallbackKey) {
        String key = fallbackKey;
        if (key == null) {
            key = failure instanceof MenuException menuException
                    ? switch (menuException.reason()) {
                        case NAME_REQUIRED -> "menu.error.nameRequired";
                        case DUPLICATE_NAME -> "menu.error.duplicateName";
                        case PRICE_INVALID -> "menu.error.priceInvalid";
                        case NOT_FOUND -> "menu.error.notFound";
                    }
                    : "menu.error.generic";
        }
        String message = key;
        Platform.runLater(() -> {
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle(strings.text("menu.error.title"));
            alert.setHeaderText(strings.text(message));
            alert.getDialogPane().setMinWidth(360);
            alert.showAndWait();
        });
    }

    private Optional<String> askName(String titleKey, String promptKey, String initial) {
        TextField field = new TextField(initial);
        VBox content = new VBox(8, new Label(strings.text(promptKey)), field);
        content.setPadding(new Insets(12));

        ButtonType save = new ButtonType(strings.text("menu.save"), ButtonBar.ButtonData.OK_DONE);
        Dialog<String> dialog = dialog(titleKey, save, content);
        dialog.setResultConverter(chosen -> chosen == save ? field.getText() : null);

        Platform.runLater(field::requestFocus);
        return dialog.showAndWait();
    }

    private Optional<ItemInput> askItem(String titleKey, String initialName, String initialPrice) {
        TextField name = new TextField(initialName);
        TextField price = new TextField(initialPrice);
        Label error = new Label();
        error.getStyleClass().add("error-text");
        error.setWrapText(true);
        error.setVisible(false);
        error.setManaged(false);

        VBox content = new VBox(8,
                new Label(strings.text("menu.itemName")), name,
                new Label(strings.text("menu.itemPrice")), price,
                error);
        content.setPadding(new Insets(12));

        ButtonType save = new ButtonType(strings.text("menu.save"), ButtonBar.ButtonData.OK_DONE);
        Dialog<ItemInput> dialog = dialog(titleKey, save, content);

        Node saveButton = dialog.getDialogPane().lookupButton(save);
        saveButton.addEventFilter(ActionEvent.ACTION, event -> {
            String problem = validateItem(name.getText(), price.getText());
            if (problem != null) {
                error.setText(strings.text(problem));
                error.setVisible(true);
                error.setManaged(true);
                event.consume();
            }
        });

        dialog.setResultConverter(chosen -> chosen == save
                ? new ItemInput(name.getText().trim(), parsePaisa(price.getText()))
                : null);

        Platform.runLater(name::requestFocus);
        return dialog.showAndWait();
    }

    /** @return the bundle key of the first problem, or null when the input is usable */
    private String validateItem(String name, String price) {
        if (name == null || name.isBlank()) {
            return "menu.error.nameRequired";
        }
        try {
            if (parsePaisa(price) < 0) {
                return "menu.error.priceInvalid";
            }
        } catch (ArithmeticException | NumberFormatException invalid) {
            return "menu.error.priceInvalid";
        }
        return null;
    }

    /** Rupees typed by the operator to exact paisa; no floating point. */
    private static long parsePaisa(String text) {
        return new BigDecimal(text.trim())
                .movePointRight(2)
                .setScale(0, RoundingMode.UNNECESSARY)
                .longValueExact();
    }

    /** A modal dialog owned by this screen; Save and Cancel are its only buttons. */
    private <T> Dialog<T> dialog(String titleKey, ButtonType save, Node content) {
        Dialog<T> dialog = new Dialog<>();
        dialog.initOwner(getScene() == null ? null : getScene().getWindow());
        dialog.setTitle(strings.text(titleKey));
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().setMinWidth(360);
        dialog.getDialogPane().getButtonTypes().addAll(
                save, new ButtonType(strings.text("menu.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE));
        return dialog;
    }

    private boolean confirm(String titleKey, String headerKey) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(strings.text(titleKey));
        alert.setHeaderText(strings.text(headerKey));
        alert.setContentText(strings.text("menu.archiveCascadeNote"));
        ButtonType yes = new ButtonType(strings.text("menu.yes"), ButtonBar.ButtonData.OK_DONE);
        ButtonType no = new ButtonType(strings.text("menu.no"), ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(yes, no);
        return alert.showAndWait().filter(chosen -> chosen == yes).isPresent();
    }

    private Category selectedCategory() {
        return categoryTable.getSelectionModel().getSelectedItem();
    }

    private Label sectionTitle(String key) {
        Label label = new Label();
        label.textProperty().bind(strings.bind(key));
        label.getStyleClass().add("section-title");
        return label;
    }

    private Label placeholder(String key) {
        Label label = new Label();
        label.textProperty().bind(strings.bind(key));
        label.getStyleClass().add("hint");
        return label;
    }

    private Button button(String key, Runnable action) {
        Button button = new Button();
        button.textProperty().bind(strings.bind(key));
        button.setOnAction(event -> action.run());
        return button;
    }

    /** A button that only makes sense while something is selected. */
    private Button needsSelection(String key, Runnable action, BooleanBinding nothingSelected) {
        Button button = button(key, action);
        button.disableProperty().bind(nothingSelected);
        return button;
    }

    private <T> TableColumn<T, String> textColumn(String key, Function<T, String> value) {
        TableColumn<T, String> column = new TableColumn<>();
        column.textProperty().bind(strings.bind(key));
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        column.setSortable(false);
        return column;
    }

    private <T> TableColumn<T, Boolean> flagColumn(String key, Function<T, Boolean> value) {
        TableColumn<T, Boolean> column = new TableColumn<>();
        column.textProperty().bind(strings.bind(key));
        column.setCellValueFactory(cell -> new SimpleBooleanProperty(value.apply(cell.getValue())));
        column.setCellFactory(CheckBoxTableCell.forTableColumn(column));
        column.setSortable(false);
        return column;
    }

    private record ItemInput(String name, long pricePaisa) {
    }
}
