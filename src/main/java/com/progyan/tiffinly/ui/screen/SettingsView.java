package com.progyan.tiffinly.ui.screen;

import com.progyan.tiffinly.hardware.printer.PrinterException;
import com.progyan.tiffinly.hardware.printer.PrintService;
import com.progyan.tiffinly.settings.PaymentMode;
import com.progyan.tiffinly.settings.ReceiptMode;
import com.progyan.tiffinly.settings.SettingsException;
import com.progyan.tiffinly.settings.SettingsService;
import com.progyan.tiffinly.settings.SettingsSnapshot;
import com.progyan.tiffinly.ui.component.Dialogs;
import com.progyan.tiffinly.ui.demo.DemoStore;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.icons.Icon;
import com.progyan.tiffinly.ui.icons.Lucide;
import com.progyan.tiffinly.ui.motion.Motion;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

/**
 * Settings: the branch settings stored in the {@code settings} table, the language
 * mirror, the customer-display control and the demo-data reset.
 *
 * <p>Values load from the service's in-memory snapshot, so opening the screen never
 * reads SQLite on the FX thread; saving runs off it. The test print uses the printer
 * worker's gateway; backup, restore, announcement and display actions stay visible
 * but disabled until their features exist.
 */
public final class SettingsView extends BorderPane {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final Strings strings;
    private final SettingsService settings;
    private final PrintService printService;
    private final DemoStore demo;
    private final Runnable openBoard;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "settings-screen");
        thread.setDaemon(true);
        return thread;
    });

    private final TextField businessName = new TextField();
    private final TextField cutoff = new TextField();
    private final ChoiceBox<ReceiptMode> receiptMode = new ChoiceBox<>();
    private final TextField receiptFooter = new TextField();
    private final ChoiceBox<PaymentMode> defaultPayment = new ChoiceBox<>();
    private final CheckBox printAuto = new CheckBox();
    private final CheckBox announceAuto = new CheckBox();
    private final CheckBox reduceMotion = new CheckBox();
    private final Spinner<Integer> displayTokens = new Spinner<>(1, 30, 12);
    private final TextField backupDir = new TextField();
    private final Spinner<Integer> backupKeep = new Spinner<>(1, 365, 30);
    private final ToggleGroup languageGroup = new ToggleGroup();
    private final Label status = new Label();
    private final Button saveButton = new Button();
    private final BooleanProperty saving = new SimpleBooleanProperty(false);

    private final ScrollPane formScroll = new ScrollPane();
    private final VBox formContent = new VBox(16);
    private VBox languagePane;
    private VBox businessPane;
    private VBox paymentsPane;
    private VBox displayPane;
    private VBox backupPane;
    private VBox shortcutsPane;
    private VBox demoPane;
    private HBox actionBar;
    private boolean twoColumn;

    public SettingsView(Strings strings, SettingsService settings, PrintService printService,
                        DemoStore demo, Runnable openBoard) {
        this.strings = strings;
        this.settings = settings;
        this.printService = printService;
        this.demo = demo;
        this.openBoard = openBoard;

        businessName.setId("business-name");
        reduceMotion.setId("reduce-motion");
        cutoff.setId("day-cutoff");
        receiptFooter.setId("receipt-footer");
        displayTokens.setId("display-tokens");
        backupDir.setId("backup-dir");
        backupKeep.setId("backup-keep");
        status.setId("settings-status");

        businessName.setMaxWidth(380);
        cutoff.setMaxWidth(160);
        receiptFooter.setMaxWidth(380);
        receiptMode.setMaxWidth(260);
        defaultPayment.setMaxWidth(260);
        receiptMode.accessibleTextProperty().bind(strings.bind("settings.receiptMode"));
        defaultPayment.accessibleTextProperty().bind(strings.bind("settings.defaultPayment"));
        backupDir.setMaxWidth(460);
        backupKeep.setMaxWidth(120);

        getStyleClass().add("settings");
        apply(settings.current());
        buildSections();
        setTop(header());
        setCenter(form());
        setBottom(actionBar());
        layoutForm(0);
        widthProperty().addListener(
                (observable, previous, current) -> layoutForm(current.doubleValue()));

        strings.localeProperty().addListener((observable, previous, current) -> {
            syncLanguage();
            refreshChoiceTexts();
        });

        // Reduced motion applies at once, then stores in the background, like language.
        reduceMotion.selectedProperty().addListener((observable, previous, chosen) -> {
            Motion.setReduced(chosen);
            worker.submit(() -> settings.saveReduceMotion(chosen));
        });
    }

    private void apply(SettingsSnapshot snapshot) {
        businessName.setText(snapshot.businessName());
        cutoff.setText(snapshot.businessDayCutoff().format(TIME));
        receiptMode.getItems().setAll(ReceiptMode.values());
        receiptMode.setValue(snapshot.receiptMode());
        receiptFooter.setText(snapshot.receiptFooter());
        defaultPayment.getItems().setAll(PaymentMode.values());
        defaultPayment.setValue(snapshot.defaultPaymentMode());
        printAuto.setSelected(snapshot.printAuto());
        announceAuto.setSelected(snapshot.announceAuto());
        reduceMotion.setSelected(settings.reduceMotion());
        Motion.setReduced(settings.reduceMotion());
        displayTokens.getValueFactory().setValue(snapshot.displayMaxTokens());
        backupDir.setText(snapshot.backupDir());
        backupKeep.getValueFactory().setValue(snapshot.backupKeep());
        refreshChoiceTexts();
    }

    private Node header() {
        Label title = bound("nav.settings", "view-title");
        HBox header = new HBox(10, title);
        header.getStyleClass().add("view-header");
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private void buildSections() {
        languagePane = languageSection();
        businessPane = businessSection();
        paymentsPane = paymentsSection();
        displayPane = displaySection();
        backupPane = backupSection();
        shortcutsPane = shortcutsSection();
        demoPane = demoSection();
    }

    private Node form() {
        formContent.getStyleClass().add("settings-form");
        formScroll.setContent(formContent);
        formScroll.setFitToWidth(true);
        formScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        return formScroll;
    }

    /** One column on a narrow screen; two columns from 1100px, with a capped width. */
    private void layoutForm(double width) {
        boolean next = width >= 1100;
        if (next == twoColumn && !formContent.getChildren().isEmpty()) {
            return;
        }
        twoColumn = next;
        double contentWidth = twoColumn ? 1360 : 660;
        for (VBox section : List.of(languagePane, businessPane, paymentsPane,
                displayPane, backupPane, shortcutsPane, demoPane)) {
            section.setMaxWidth(twoColumn ? Double.MAX_VALUE : contentWidth);
        }

        formContent.getChildren().clear();
        if (twoColumn) {
            GridPane grid = new GridPane();
            grid.setHgap(16);
            grid.setVgap(16);
            ColumnConstraints left = new ColumnConstraints();
            left.setPercentWidth(50);
            ColumnConstraints right = new ColumnConstraints();
            right.setPercentWidth(50);
            grid.getColumnConstraints().addAll(left, right);
            grid.add(languagePane, 0, 0, 2, 1);
            grid.add(businessPane, 0, 1);
            grid.add(displayPane, 1, 1);
            grid.add(paymentsPane, 0, 2);
            grid.add(backupPane, 1, 2);
            grid.add(shortcutsPane, 0, 3);
            grid.add(demoPane, 1, 3);
            formContent.getChildren().add(grid);
        } else {
            formContent.getChildren().addAll(languagePane, businessPane, paymentsPane,
                    displayPane, backupPane, shortcutsPane, demoPane);
        }
        formContent.setMaxWidth(contentWidth);
        if (actionBar != null) {
            actionBar.setMaxWidth(contentWidth);
        }
    }

    private VBox languageSection() {
        HBox choices = new HBox(6);
        for (Locale locale : Strings.supported()) {
            ToggleButton button = new ToggleButton();
            button.textProperty().bind(strings.bind("lang." + locale.getLanguage()));
            button.setUserData(locale);
            button.setToggleGroup(languageGroup);
            button.getStyleClass().add("filter-button");
            if (locale.equals(strings.locale())) {
                button.setSelected(true);
            }
            choices.getChildren().add(button);
        }
        languageGroup.selectedToggleProperty().addListener((observable, previous, selected) -> {
            if (selected == null) {
                languageGroup.selectToggle(previous);
                return;
            }
            strings.setLocale((Locale) selected.getUserData());
        });
        return section("settings.language", choices, hint("settings.languageNote"));
    }

    private VBox businessSection() {
        return section("settings.business",
                field("settings.businessName", businessName),
                field("settings.dayCutoff", cutoff),
                field("settings.receiptMode", receiptMode),
                field("settings.receiptFooter", receiptFooter));
    }

    private VBox paymentsSection() {
        printAuto.textProperty().bind(strings.bind("settings.printAuto"));
        announceAuto.textProperty().bind(strings.bind("settings.announceAuto"));
        return section("settings.payments",
                field("settings.defaultPayment", defaultPayment),
                printAuto,
                announceAuto,
                hint("settings.paymentsNote"));
    }

    private VBox displaySection() {
        displayTokens.setPrefWidth(110);
        displayTokens.setEditable(false);

        Button board = new Button();
        board.textProperty().bind(strings.bind("settings.openBoard"));
        board.setGraphic(Lucide.icon(Icon.MONITOR, 16));
        board.getStyleClass().add("button");
        board.setOnAction(event -> openBoard.run());

        HBox row = new HBox(10, field("settings.displayMaxTokens", displayTokens), board);
        row.setAlignment(Pos.BOTTOM_LEFT);
        reduceMotion.textProperty().bind(strings.bind("settings.reduceMotion"));
        return section("settings.display", row, reduceMotion,
                hint("settings.reduceMotionNote"), hint("settings.displayNote"));
    }

    private VBox shortcutsSection() {
        Label list = hint("settings.shortcutsList");
        list.getStyleClass().add("shortcut-list");
        return section("settings.shortcuts", list);
    }

    private VBox backupSection() {
        backupDir.setPrefColumnCount(28);
        backupKeep.setPrefWidth(110);
        backupKeep.setEditable(false);

        Button testPrint = new Button();
        testPrint.setId("test-print");
        testPrint.textProperty().bind(strings.bind("settings.testPrint"));
        testPrint.getStyleClass().add("button");
        testPrint.setOnAction(event -> testPrint());

        HBox buttons = new HBox(8,
                disabled("settings.backupNow"),
                disabled("settings.restore"),
                testPrint,
                disabled("settings.testAnnounce"),
                disabled("settings.testDisplay"));
        buttons.setAlignment(Pos.CENTER_LEFT);
        return section("settings.backup",
                field("settings.backupDir", backupDir),
                field("settings.backupKeep", backupKeep),
                buttons,
                hint("settings.notBuilt"));
    }

    private VBox demoSection() {
        Button reset = new Button();
        reset.textProperty().bind(strings.bind("settings.resetDemo"));
        reset.getStyleClass().addAll("action-danger", "reset-demo");
        reset.setOnAction(event -> askResetDemo());
        return section("settings.demo", hint("settings.demoNote"), reset);
    }

    private Node actionBar() {
        saveButton.textProperty().bind(Bindings.when(saving)
                .then(strings.bind("settings.saving"))
                .otherwise(strings.bind("settings.save")));
        saveButton.getStyleClass().addAll("action-primary", "save-settings");
        saveButton.setOnAction(event -> save());

        status.getStyleClass().add("hint");
        status.setWrapText(true);
        status.accessibleTextProperty().bind(status.textProperty());

        actionBar = new HBox(12, saveButton, status);
        actionBar.setAlignment(Pos.CENTER_LEFT);
        actionBar.getStyleClass().add("settings-actions");
        return actionBar;
    }

    // --- test print -----------------------------------------------------------

    /** The device call runs off the FX thread and reports pass or fail in the status line. */
    private void testPrint() {
        showSaved("settings.testPrinting");
        worker.submit(() -> {
            try {
                printService.testPrint();
                Platform.runLater(() -> showSaved("settings.testPrintOk"));
            } catch (PrinterException | RuntimeException failure) {
                Platform.runLater(() -> showError("settings.testPrintFailed"));
            }
        });
    }

    // --- saving ---------------------------------------------------------------

    private void save() {
        clearStatus();
        LocalTime parsedCutoff;
        try {
            parsedCutoff = LocalTime.parse(cutoff.getText().trim(), TIME);
        } catch (DateTimeParseException invalid) {
            showError("settings.error.cutoffInvalid");
            cutoff.requestFocus();
            return;
        }
        SettingsSnapshot next = new SettingsSnapshot(
                businessName.getText(),
                parsedCutoff,
                receiptMode.getValue() == null ? ReceiptMode.DETAILED : receiptMode.getValue(),
                receiptFooter.getText(),
                defaultPayment.getValue() == null ? PaymentMode.CASH : defaultPayment.getValue(),
                printAuto.isSelected(),
                announceAuto.isSelected(),
                displayTokens.getValue() == null ? 0 : displayTokens.getValue(),
                backupDir.getText(),
                backupKeep.getValue() == null ? 0 : backupKeep.getValue());

        saving.set(true);
        saveButton.setDisable(true);
        worker.submit(() -> {
            try {
                SettingsSnapshot saved = settings.save(next);
                Platform.runLater(() -> {
                    saving.set(false);
                    saveButton.setDisable(false);
                    apply(saved);
                    showSaved("settings.saved");
                });
            } catch (SettingsException failure) {
                Platform.runLater(() -> {
                    saving.set(false);
                    saveButton.setDisable(false);
                    showError(keyOf(failure));
                });
            } catch (RuntimeException failure) {
                Platform.runLater(() -> {
                    saving.set(false);
                    saveButton.setDisable(false);
                    showError("settings.error.generic");
                });
            }
        });
    }

    private static String keyOf(SettingsException failure) {
        return switch (failure.reason()) {
            case NAME_REQUIRED -> "settings.error.nameRequired";
            case TOKENS_INVALID -> "settings.error.tokensInvalid";
            case KEEP_INVALID -> "settings.error.keepInvalid";
            case LANGUAGE_UNSUPPORTED -> "settings.error.generic";
        };
    }

    private void askResetDemo() {
        ButtonType reset = new ButtonType(
                strings.text("settings.resetDemo"), ButtonBar.ButtonData.OK_DONE);
        ButtonType keep = new ButtonType(
                strings.text("menu.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert alert = Dialogs.alert(Alert.AlertType.CONFIRMATION,
                getScene() == null ? null : getScene().getWindow(),
                strings.text("settings.reset.title"), strings.text("settings.reset.header"));
        alert.getButtonTypes().setAll(reset, keep);
        Dialogs.styleButton(alert.getDialogPane(), reset, "action-danger");
        if (alert.showAndWait().filter(chosen -> chosen == reset).isPresent()) {
            demo.reset();
            showSaved("settings.demoReset.done");
        }
    }

    // --- helpers --------------------------------------------------------------

    private void syncLanguage() {
        for (Toggle toggle : languageGroup.getToggles()) {
            if (toggle.getUserData().equals(strings.locale())) {
                toggle.setSelected(true);
                return;
            }
        }
    }

    private void refreshChoiceTexts() {
        localize(receiptMode, List.of(ReceiptMode.values()),
                mode -> strings.text(mode == ReceiptMode.TOKEN_ONLY
                        ? "settings.receiptMode.tokenOnly"
                        : "settings.receiptMode.detailed"));
        localize(defaultPayment, List.of(PaymentMode.values()),
                mode -> strings.text("pay." + mode.name().toLowerCase(Locale.ROOT)));
    }

    private <T> void localize(ChoiceBox<T> box, List<T> values, Function<T, String> text) {
        T selected = box.getValue();
        box.setConverter(new StringConverter<>() {
            @Override
            public String toString(T value) {
                return value == null ? "" : text.apply(value);
            }

            @Override
            public T fromString(String value) {
                return null;
            }
        });
        box.getItems().setAll(values);
        box.setValue(selected);
    }

    private void showSaved(String key) {
        status.getStyleClass().setAll("hint");
        status.setText(strings.text(key));
    }

    private void showError(String key) {
        status.getStyleClass().setAll("error-text");
        status.setText(strings.text(key));
    }

    private void clearStatus() {
        status.setText("");
    }

    private VBox section(String titleKey, Node... children) {
        VBox box = new VBox(10);
        box.getChildren().add(bound(titleKey, "section-title"));
        box.getChildren().addAll(children);
        box.getStyleClass().addAll("surface", "settings-section");
        return box;
    }

    private VBox field(String labelKey, Node control) {
        Label label = bound(labelKey, "field-label");
        label.setLabelFor(control);
        VBox box = new VBox(4, label, control);
        return box;
    }

    private Label hint(String key) {
        Label label = bound(key, "hint");
        label.setWrapText(true);
        return label;
    }

    private Button disabled(String key) {
        Button button = new Button();
        button.textProperty().bind(strings.bind(key));
        button.getStyleClass().add("button");
        button.setDisable(true);
        Tooltip note = new Tooltip();
        note.textProperty().bind(strings.bind("settings.notBuilt"));
        button.setTooltip(note);
        return button;
    }

    private Label bound(String key, String styleClass) {
        Label label = new Label();
        label.textProperty().bind(strings.bind(key));
        label.getStyleClass().add(styleClass);
        return label;
    }
}
