package com.progyan.tiffinly.ui.screen;

import com.progyan.tiffinly.backup.BackupException;
import com.progyan.tiffinly.backup.BackupService;
import com.progyan.tiffinly.hardware.audio.AnnouncementService;
import com.progyan.tiffinly.hardware.audio.AudioException;
import com.progyan.tiffinly.hardware.printer.PrinterException;
import com.progyan.tiffinly.hardware.printer.PrintService;
import com.progyan.tiffinly.settings.PaymentMode;
import com.progyan.tiffinly.settings.ReceiptMode;
import com.progyan.tiffinly.settings.SettingsException;
import com.progyan.tiffinly.settings.SettingsService;
import com.progyan.tiffinly.settings.SettingsSnapshot;
import com.progyan.tiffinly.ui.component.Dialogs;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.icons.Icon;
import com.progyan.tiffinly.ui.icons.Lucide;
import com.progyan.tiffinly.ui.motion.Motion;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.function.Supplier;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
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
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Screen;
import javafx.util.Duration;
import javafx.util.StringConverter;

/**
 * Settings: the branch settings stored in the {@code settings} table, the language
 * mirror, the customer board screen, and the device tests.
 *
 * <p>Values load from the service's in-memory snapshot, so opening the screen never
 * reads SQLite on the FX thread; saving, backups and device tests run off it. A
 * backup writes a snapshot and reports where it went. A restore checks the chosen
 * file, keeps a safety copy and finishes at the next start, so no live database is
 * replaced under a running order.
 */
public final class SettingsView extends BorderPane implements ShownView {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final Strings strings;
    private final SettingsService settings;
    private final PrintService printService;
    private final AnnouncementService announcements;
    private final BackupService backups;
    private final Runnable openBoard;
    private final Supplier<List<Screen>> screens;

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
    private final ChoiceBox<Integer> boardScreen = new ChoiceBox<>();
    private final Label displayWarning = new Label();
    private final TextField backupDir = new TextField();
    private final Spinner<Integer> backupKeep = new Spinner<>(1, 365, 30);
    private final ToggleGroup languageGroup = new ToggleGroup();
    private final Label printerFailures = new Label();
    private final Label unsaved = new Label();
    private final Label status = new Label();
    private final Button saveButton = new Button();
    private final Button backupButton = new Button();
    private final Button restoreButton = new Button();
    private final Button testPrintButton = new Button();
    private final Button testAnnounceButton = new Button();
    private final Button testDisplayButton = new Button();
    private final BooleanProperty saving = new SimpleBooleanProperty(false);

    private final ScrollPane formScroll = new ScrollPane();
    private final VBox formContent = new VBox(16);
    private VBox languagePane;
    private VBox businessPane;
    private VBox paymentsPane;
    private VBox displayPane;
    private VBox backupPane;
    private VBox shortcutsPane;
    private HBox actionBar;
    private boolean twoColumn;

    private int failedPrints;
    private String failureReason = "";
    private boolean applying;

    public SettingsView(Strings strings, SettingsService settings, PrintService printService,
                        AnnouncementService announcements, BackupService backups,
                        Runnable openBoard) {
        this(strings, settings, printService, announcements, backups, openBoard,
                Screen::getScreens);
    }

    /**
     * @param screens where the board screen picker reads the displays; the shell
     *                passes the real ones, and a test can pass a fixed list so the
     *                result does not change with the hardware
     */
    public SettingsView(Strings strings, SettingsService settings, PrintService printService,
                        AnnouncementService announcements, BackupService backups,
                        Runnable openBoard, Supplier<List<Screen>> screens) {
        this.strings = strings;
        this.screens = screens;
        this.settings = settings;
        this.printService = printService;
        this.announcements = announcements;
        this.backups = backups;
        this.openBoard = openBoard;

        businessName.setId("business-name");
        reduceMotion.setId("reduce-motion");
        cutoff.setId("day-cutoff");
        receiptFooter.setId("receipt-footer");
        displayTokens.setId("display-tokens");
        boardScreen.setId("board-screen");
        displayWarning.setId("display-warning");
        backupDir.setId("backup-dir");
        backupKeep.setId("backup-keep");
        printerFailures.setId("printer-failures");
        status.setId("settings-status");
        unsaved.setId("settings-unsaved");

        businessName.setMaxWidth(380);
        cutoff.setMaxWidth(160);
        receiptFooter.setMaxWidth(380);
        receiptMode.setMaxWidth(260);
        defaultPayment.setMaxWidth(260);
        receiptMode.accessibleTextProperty().bind(strings.bind("settings.receiptMode"));
        defaultPayment.accessibleTextProperty().bind(strings.bind("settings.defaultPayment"));
        boardScreen.accessibleTextProperty().bind(strings.bind("settings.boardScreen"));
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
            refreshScreens();
            renderPrinterFailures();
        });

        // Reduced motion applies at once, then stores in the background, like language.
        reduceMotion.selectedProperty().addListener((observable, previous, chosen) -> {
            Motion.setReduced(chosen);
            worker.submit(() -> settings.saveReduceMotion(chosen));
        });

        // The print service has no callback, so a cheap poll keeps its warning honest.
        Timeline poll = new Timeline(new KeyFrame(Duration.seconds(2), event -> readPrinterState()));
        poll.setCycleCount(Timeline.INDEFINITE);
        poll.play();
        readPrinterState();
        trackEdits();
    }

    /** Any edit on the form raises the unsaved marker; saving or reloading clears it. */
    private void trackEdits() {
        businessName.textProperty().addListener((observable, previous, current) -> refreshDirty());
        cutoff.textProperty().addListener((observable, previous, current) -> refreshDirty());
        receiptFooter.textProperty().addListener((observable, previous, current) -> refreshDirty());
        receiptMode.valueProperty().addListener((observable, previous, current) -> refreshDirty());
        defaultPayment.valueProperty().addListener((observable, previous, current) -> refreshDirty());
        printAuto.selectedProperty().addListener((observable, previous, current) -> refreshDirty());
        announceAuto.selectedProperty().addListener((observable, previous, current) -> refreshDirty());
        displayTokens.valueProperty().addListener((observable, previous, current) -> refreshDirty());
        boardScreen.valueProperty().addListener((observable, previous, current) -> refreshDirty());
        backupDir.textProperty().addListener((observable, previous, current) -> refreshDirty());
        backupKeep.valueProperty().addListener((observable, previous, current) -> refreshDirty());
    }

    /** True when the form no longer matches the stored snapshot, or holds unusable text. */
    private void refreshDirty() {
        if (applying) {
            return;
        }
        boolean dirty;
        try {
            dirty = !readForm().equals(settings.current());
        } catch (RuntimeException invalid) {
            dirty = true;
        }
        unsaved.setVisible(dirty);
        unsaved.setManaged(dirty);
    }

    /** The snapshot the form currently describes; the cutoff must parse. */
    private SettingsSnapshot readForm() {
        return new SettingsSnapshot(
                businessName.getText(),
                LocalTime.parse(cutoff.getText().trim(), TIME),
                receiptMode.getValue() == null ? ReceiptMode.DETAILED : receiptMode.getValue(),
                receiptFooter.getText(),
                defaultPayment.getValue() == null ? PaymentMode.CASH : defaultPayment.getValue(),
                printAuto.isSelected(),
                announceAuto.isSelected(),
                displayTokens.getValue() == null ? 0 : displayTokens.getValue(),
                boardScreen.getValue() == null ? 1 : boardScreen.getValue(),
                backupDir.getText(),
                backupKeep.getValue() == null ? 0 : backupKeep.getValue());
    }

    private void apply(SettingsSnapshot snapshot) {
        applying = true;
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
        boardScreen.setValue(snapshot.displayScreenIndex());
        backupDir.setText(snapshot.backupDir());
        backupKeep.getValueFactory().setValue(snapshot.backupKeep());
        refreshChoiceTexts();
        refreshScreens();
        applying = false;
        refreshDirty();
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
                displayPane, backupPane, shortcutsPane)) {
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
            formContent.getChildren().add(grid);
        } else {
            formContent.getChildren().addAll(languagePane, businessPane, paymentsPane,
                    displayPane, backupPane, shortcutsPane);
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
        printerFailures.getStyleClass().add("error-text");
        printerFailures.setWrapText(true);
        printerFailures.setVisible(false);
        printerFailures.setManaged(false);
        return section("settings.payments",
                field("settings.defaultPayment", defaultPayment),
                printAuto,
                announceAuto,
                hint("settings.paymentsNote"),
                printerFailures);
    }

    private VBox displaySection() {
        displayTokens.setPrefWidth(110);
        displayTokens.setEditable(false);
        boardScreen.setMaxWidth(320);
        displayWarning.getStyleClass().add("error-text");
        displayWarning.setWrapText(true);
        // Shown or hidden by refreshScreens, which also runs before the section is built.

        Button board = new Button();
        board.textProperty().bind(strings.bind("settings.openBoard"));
        board.setGraphic(Lucide.icon(Icon.MONITOR, 16));
        board.getStyleClass().add("button");
        board.setOnAction(event -> openBoard.run());

        HBox row = new HBox(10, field("settings.displayMaxTokens", displayTokens), board);
        row.setAlignment(Pos.BOTTOM_LEFT);
        reduceMotion.textProperty().bind(strings.bind("settings.reduceMotion"));
        return section("settings.display", row,
                field("settings.boardScreen", boardScreen),
                displayWarning,
                reduceMotion,
                hint("settings.reduceMotionNote"),
                hint("settings.displayNote"));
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

        backupButton.setId("backup-now");
        backupButton.textProperty().bind(strings.bind("settings.backupNow"));
        backupButton.getStyleClass().add("button");
        backupButton.setOnAction(event -> backupNow());

        restoreButton.setId("restore-backup");
        restoreButton.textProperty().bind(strings.bind("settings.restore"));
        restoreButton.getStyleClass().add("button");
        restoreButton.setOnAction(event -> chooseRestore());

        testPrintButton.setId("test-print");
        testPrintButton.textProperty().bind(strings.bind("settings.testPrint"));
        testPrintButton.getStyleClass().add("button");
        testPrintButton.setOnAction(event -> testPrint());

        testAnnounceButton.setId("test-announce");
        testAnnounceButton.textProperty().bind(strings.bind("settings.testAnnounce"));
        testAnnounceButton.getStyleClass().add("button");
        testAnnounceButton.setOnAction(event -> testAnnouncement());

        testDisplayButton.setId("test-display");
        testDisplayButton.textProperty().bind(strings.bind("settings.testDisplay"));
        testDisplayButton.getStyleClass().add("button");
        testDisplayButton.setOnAction(event -> testDisplay());

        HBox buttons = new HBox(8,
                backupButton, restoreButton, testPrintButton, testAnnounceButton,
                testDisplayButton);
        buttons.setAlignment(Pos.CENTER_LEFT);

        return section("settings.backup",
                field("settings.backupDir", backupDir),
                field("settings.backupKeep", backupKeep),
                buttons,
                hint("settings.restoreNote"));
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

        unsaved.textProperty().bind(strings.bind("settings.unsaved"));
        unsaved.getStyleClass().add("hint");
        unsaved.setVisible(false);
        unsaved.setManaged(false);
        unsaved.setAccessibleText(strings.text("settings.unsaved"));

        actionBar = new HBox(12, saveButton, unsaved, status);
        actionBar.setAlignment(Pos.CENTER_LEFT);
        actionBar.getStyleClass().add("settings-actions");
        return actionBar;
    }

    // --- printer state --------------------------------------------------------

    /** Reads failure state off the FX thread; the label appears only when something failed. */
    private void readPrinterState() {
        worker.submit(() -> {
            int failed = printService.failedOrderCount();
            String reason = printService.lastFailureReason();
            Platform.runLater(() -> {
                failedPrints = failed;
                failureReason = reason == null ? "" : reason;
                renderPrinterFailures();
            });
        });
    }

    private void renderPrinterFailures() {
        boolean show = failedPrints > 0;
        printerFailures.setVisible(show);
        printerFailures.setManaged(show);
        if (!show) {
            printerFailures.setText("");
            return;
        }
        String text = String.format(strings.text("settings.printerFailed"), failedPrints);
        if (!failureReason.isBlank()) {
            text = text + " " + String.format(strings.text("settings.printerReason"),
                    failureReason);
        }
        printerFailures.setText(text);
    }

    // --- device tests and backups --------------------------------------------

    /** The device call runs off the FX thread and reports pass or fail in the status line. */
    private void testPrint() {
        showSaved("settings.testPrinting");
        runOnce(testPrintButton, () -> {
            try {
                printService.testPrint();
                Platform.runLater(() -> showSaved("settings.testPrintOk"));
            } catch (PrinterException | RuntimeException failure) {
                Platform.runLater(() -> showError("settings.testPrintFailed"));
            }
        });
    }

    private void testAnnouncement() {
        showSaved("settings.testAnnouncing");
        runOnce(testAnnounceButton, () -> {
            try {
                announcements.testAnnouncement();
                Platform.runLater(() -> showSaved("settings.testAnnounceOk"));
            } catch (AudioException | RuntimeException failure) {
                Platform.runLater(() -> showError("settings.testAnnounceFailed"));
            }
        });
    }

    private void testDisplay() {
        openBoard.run();
        showSaved("settings.testDisplayShown");
    }

    private void backupNow() {
        showSaved("settings.backingUp");
        runOnce(backupButton, () -> {
            try {
                Path file = backups.backupNow();
                Platform.runLater(() -> showSaved("settings.backupOk", file.toString()));
            } catch (BackupException failure) {
                Platform.runLater(() -> showError(keyOf(failure.reason())));
            } catch (RuntimeException failure) {
                Platform.runLater(() -> showError("settings.backupFailed"));
            }
        });
    }

    private void chooseRestore() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(strings.text("settings.restore.title"));
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Database backup", "*.db"));
        Path dir = Path.of(backupDir.getText().trim());
        if (Files.isDirectory(dir)) {
            chooser.setInitialDirectory(dir.toFile());
        }
        File chosen = chooser.showOpenDialog(getScene() == null ? null : getScene().getWindow());
        if (chosen == null) {
            return;
        }
        ButtonType restore = new ButtonType(
                strings.text("settings.restore"), ButtonBar.ButtonData.OK_DONE);
        ButtonType keep = new ButtonType(
                strings.text("menu.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert alert = Dialogs.alert(Alert.AlertType.CONFIRMATION,
                getScene() == null ? null : getScene().getWindow(),
                strings.text("settings.restore.header"), strings.text("settings.restore.body"));
        alert.getButtonTypes().setAll(restore, keep);
        Dialogs.styleButton(alert.getDialogPane(), restore, "action-danger");
        if (alert.showAndWait().filter(chosen2 -> chosen2 == restore).isEmpty()) {
            return;
        }
        runOnce(restoreButton, () -> {
            try {
                BackupService.RestoreStage stage = backups.stageRestore(chosen.toPath());
                Platform.runLater(() -> showSaved("settings.restoreStaged",
                        stage.safetyCopy().toString()));
            } catch (BackupException failure) {
                Platform.runLater(() -> showError(keyOf(failure.reason())));
            } catch (RuntimeException failure) {
                Platform.runLater(() -> showError("settings.restoreFailed"));
            }
        });
    }

    /** One action at a time on a button, so a second click cannot queue work twice. */
    private void runOnce(Button button, Runnable task) {
        button.setDisable(true);
        worker.submit(() -> {
            try {
                task.run();
            } finally {
                Platform.runLater(() -> button.setDisable(false));
            }
        });
    }

    private String keyOf(BackupException.Reason reason) {
        return switch (reason) {
            case DIR_UNAVAILABLE -> "settings.dirUnavailable";
            case WRITE_FAILED -> "settings.backupFailed";
            case CANDIDATE_INVALID -> "settings.restoreInvalid";
            case CANDIDATE_TOO_NEW -> "settings.restoreTooNew";
            case RESTORE_FAILED -> "settings.restoreFailed";
        };
    }

    // --- saving ---------------------------------------------------------------

        private void save() {
        clearStatus();
        SettingsSnapshot next;
        try {
            next = readForm();
        } catch (DateTimeParseException invalid) {
            showError("settings.error.cutoffInvalid");
            cutoff.requestFocus();
            return;
        }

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

    /**
     * The shell calls this when the screen is shown. Only the screen picker is read
     * again; the form keeps an unsaved edit.
     */
    @Override
    public void onShown() {
        refreshScreens();
    }

    /** The screens can be plugged in or removed while the app runs. */
    private void refreshScreens() {
        List<Screen> screens = List.copyOf(this.screens.get());
        Integer selected = boardScreen.getValue();
        // The stored screen stays selectable even when it is unplugged, so it can be seen.
        int highest = Math.max(screens.size() - 1, selected == null ? 0 : selected);
        List<Integer> indexes = new ArrayList<>();
        for (int index = 0; index <= highest; index++) {
            indexes.add(index);
        }
        boardScreen.getItems().setAll(indexes);
        boardScreen.setConverter(new StringConverter<>() {
            @Override
            public String toString(Integer index) {
                if (index == null) {
                    return "";
                }
                if (index >= screens.size()) {
                    return String.format(strings.text("settings.screenMissing"), index + 1);
                }
                var bounds = screens.get(index).getBounds();
                return String.format(strings.text("settings.screen"),
                        index + 1, (int) bounds.getWidth() + "x" + (int) bounds.getHeight());
            }

            @Override
            public Integer fromString(String value) {
                return selected;
            }
        });
        boardScreen.setValue(selected);
        boolean missing = selected != null && selected >= screens.size();
        displayWarning.setText(missing ? strings.text("settings.displayMissing") : "");
        displayWarning.setVisible(missing);
        displayWarning.setManaged(missing);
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

    private void showSaved(String key, String detail) {
        status.getStyleClass().setAll("hint");
        status.setText(String.format(strings.text(key), detail));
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

    private Label bound(String key, String styleClass) {
        Label label = new Label();
        label.textProperty().bind(strings.bind(key));
        label.getStyleClass().add(styleClass);
        return label;
    }
}
