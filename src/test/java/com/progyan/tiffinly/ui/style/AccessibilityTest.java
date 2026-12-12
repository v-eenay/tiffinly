package com.progyan.tiffinly.ui.style;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.menu.Category;
import com.progyan.tiffinly.menu.MenuItem;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.hardware.audio.AnnouncementService;
import com.progyan.tiffinly.hardware.printer.PrintService;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.payments.PaymentMethod;
import com.progyan.tiffinly.payments.PaymentService;
import com.progyan.tiffinly.settings.PaymentMode;
import com.progyan.tiffinly.settings.ReceiptMode;
import com.progyan.tiffinly.settings.SettingsService;
import com.progyan.tiffinly.settings.SettingsSnapshot;
import com.progyan.tiffinly.ui.OrderStatusUpdates;
import com.progyan.tiffinly.ui.board.CustomerBoardState;
import com.progyan.tiffinly.ui.component.PaymentDialog;
import com.progyan.tiffinly.ui.component.RefundDialog;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.shell.Shell;
import com.progyan.tiffinly.ui.shell.ViewId;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.ComboBoxBase;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableColumnBase;
import javafx.scene.control.TableView;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Sprint 5 gate: named fields, named chips, 40px targets and no accidental sorting. */
class AccessibilityTest {

    private static final Category SNACKS = new Category("c1", "Snacks", 0, true, false);
    private static final MenuItem MOMO =
            new MenuItem("i1", "c1", "Veg Momo", 8000, 0, true, false);
    private static final MenuItem TEA =
            new MenuItem("i2", "c1", "Masala Tea", 3000, 1, true, false);
    private static final SettingsSnapshot SETTINGS = new SettingsSnapshot(
            "Tiffinly Canteen", LocalTime.MIDNIGHT, ReceiptMode.DETAILED, "Thank you",
            PaymentMode.CASH, true, false, 12, 1, "D:/backups", 30);

    @BeforeAll
    static void startToolkit() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        try {
            Platform.startup(started::countDown);
        } catch (IllegalStateException alreadyRunning) {
            started.countDown();
        }
        assertTrue(started.await(15, TimeUnit.SECONDS));
        Platform.setImplicitExit(false);
    }

    @Test
    void everyFieldHasANameAndEveryChipHasAccessibleText() throws Exception {
        Holder holder = shell();
        for (ViewId id : ViewId.values()) {
            List<String> problems = onFxValue(() -> {
                holder.shell().select(id);
                holder.scene().getRoot().applyCss();
                holder.scene().getRoot().layout();
                return namingProblems(holder.scene().getRoot(), id);
            });
            Thread.sleep(250);
            List<String> after = onFxValue(() -> {
                holder.scene().getRoot().applyCss();
                holder.scene().getRoot().layout();
                return namingProblems(holder.scene().getRoot(), id);
            });
            problems.addAll(after);
            assertTrue(problems.isEmpty(), String.join("\n", problems));
        }
    }

    @Test
    void steppersAndChipsAreAtLeastFortyPixels() throws Exception {
        Holder holder = shell();
        List<String> problems = onFxValue(() -> {
            holder.shell().select(ViewId.POS);
            holder.scene().getRoot().applyCss();
            holder.scene().getRoot().layout();
            // The cart starts empty now that the POS is real; add one line to measure.
            Node item = holder.scene().getRoot().lookup(".item-button");
            assertNotNull(item, "the POS should show at least one item");
            ((Button) item).fire();
            holder.scene().getRoot().applyCss();
            holder.scene().getRoot().layout();
            List<String> found = new java.util.ArrayList<>();
            for (Node node : holder.scene().getRoot().lookupAll(".qty-button")) {
                Button button = (Button) node;
                if (button.getMinWidth() < 40 || button.getMinHeight() < 40) {
                    found.add("quantity button is " + button.getMinWidth() + "x"
                            + button.getMinHeight());
                }
            }
            for (String family : List.of(".pay-button", ".filter-button", ".lang-button")) {
                for (Node node : holder.scene().getRoot().lookupAll(family)) {
                    if (((javafx.scene.layout.Region) node).getMinHeight() < 40) {
                        found.add(family + " is shorter than 40px");
                    }
                }
            }
            assertEquals(2, holder.scene().getRoot().lookupAll(".qty-button").size(),
                    "the cart should show one line with both steppers");
            return found;
        });
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void choiceBoxesAndFilterButtonsAreNamedAndFortyPixels() throws Exception {
        Holder holder = shell();
        List<String> problems = new java.util.ArrayList<>();
        int[] counts = new int[2];
        onFx(() -> {
            for (ViewId id : ViewId.values()) {
                holder.shell().select(id);
                holder.scene().getRoot().applyCss();
                holder.scene().getRoot().layout();
                for (Node node : holder.scene().getRoot().lookupAll("*")) {
                    if (node instanceof ChoiceBox<?> box) {
                        counts[0]++;
                        String name = box.getAccessibleText();
                        if (name == null || name.isBlank()) {
                            problems.add(id + ": ChoiceBox has no accessible text");
                        }
                    }
                }
                for (Node node : holder.scene().getRoot().lookupAll(".filter-button")) {
                    ToggleButton button = (ToggleButton) node;
                    counts[1]++;
                    if (button.getText() == null || button.getText().isBlank()) {
                        problems.add(id + ": filter button has no text");
                    }
                    if (button.getMinHeight() < 40) {
                        problems.add(id + ": filter button '" + button.getText()
                                + "' is shorter than 40px");
                    }
                    if (button.getHeight() > 0 && button.getHeight() < 40) {
                        problems.add(id + ": filter button '" + button.getText()
                                + "' draws at " + button.getHeight() + "px");
                    }
                }
            }
        });
        assertTrue(problems.isEmpty(), String.join("\n", problems));
        assertTrue(counts[0] >= 2, "Settings should show two ChoiceBox fields, saw " + counts[0]);
        assertTrue(counts[1] >= 10,
                "Orders, Reports and Settings should show filter buttons, saw " + counts[1]);
    }

    @Test
    void paymentAndRefundDialogsAreNamedAndHaveFortyPixelButtons() throws Exception {
        List<String> problems = onFxValue(() -> {
            Strings strings = new Strings(Locale.ENGLISH);
            List<String> found = new java.util.ArrayList<>();
            List<Dialog<?>> dialogs = List.of(
                    PaymentDialog.build(strings, 12000, PaymentMethod.CASH),
                    RefundDialog.build(strings, 12000));
            List<String> fields = List.of(".payment-reference", ".refund-reason");
            for (int index = 0; index < dialogs.size(); index++) {
                Dialog<?> dialog = dialogs.get(index);
                DialogPane pane = dialog.getDialogPane();
                // The dialog already owns a scene for its pane; style that scene.
                assertNotNull(pane.getScene(), "the dialog pane should have a scene");
                pane.getScene().getStylesheets().add(
                        AccessibilityTest.class.getResource("/ui/app.css").toExternalForm());
                pane.applyCss();
                pane.layout();
                // Guard against a vacuous pass: the dialog must hold its one field.
                assertNotNull(pane.lookup(fields.get(index)),
                        dialog.getTitle() + " should hold " + fields.get(index));
                found.addAll(namingProblems(pane, dialog.getTitle()));
                for (javafx.scene.control.ButtonType type : pane.getButtonTypes()) {
                    Node button = pane.lookupButton(type);
                    assertNotNull(button, "the dialog has a button for " + type.getText());
                    if (!button.getStyleClass().contains("button")) {
                        found.add("dialog button '" + type.getText() + "' has no base style");
                    }
                    if (((javafx.scene.layout.Region) button).getMinHeight() < 40) {
                        found.add("dialog button '" + type.getText()
                                + "' is shorter than 40px");
                    }
                    boolean confirms =
                            type.getButtonData() == javafx.scene.control.ButtonBar.ButtonData.OK_DONE;
                    boolean coloured = button.getStyleClass().contains("action-primary")
                            || button.getStyleClass().contains("action-danger");
                    if (confirms && !coloured) {
                        found.add("dialog button '" + type.getText()
                                + "' has no primary or danger style");
                    }
                }
                for (Node node : pane.lookupAll(".radio-button")) {
                    RadioButton radio = (RadioButton) node;
                    if (radio.getText() == null || radio.getText().isBlank()) {
                        found.add("a payment method radio button has no text");
                    }
                }
            }
            return found;
        });
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void orderAndReportTablesDoNotSort() throws Exception {
        Holder holder = shell();
        onFx(() -> holder.shell().select(ViewId.ORDERS));
        Thread.sleep(150);
        List<String> problems = onFxValue(() -> {
            holder.scene().getRoot().applyCss();
            holder.scene().getRoot().layout();
            List<String> found = new java.util.ArrayList<>();
            for (String selector : List.of(".orders-table", ".payment-table")) {
                if (selector.equals(".payment-table")) {
                    holder.shell().select(ViewId.REPORTS);
                    holder.scene().getRoot().applyCss();
                    holder.scene().getRoot().layout();
                }
                Node node = holder.scene().getRoot().lookup(selector);
                assertTrue(node instanceof TableView<?>, selector + " should exist");
                TableView<?> table = (TableView<?>) node;
                assertFalse(table.getColumns().isEmpty(), selector + " should have columns");
                for (TableColumnBase<?, ?> column : table.getColumns()) {
                    if (column.isSortable()) {
                        found.add(selector + " column '" + column.getText() + "' sorts");
                    }
                }
            }
            return found;
        });
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void ordersShowsWhyHardwareActionsAreDisabled() throws Exception {
        Holder holder = shell();
        String note = onFxValue(() -> {
            holder.shell().select(ViewId.ORDERS);
            holder.scene().getRoot().applyCss();
            holder.scene().getRoot().layout();
            Node node = holder.scene().getRoot().lookup(".hardware-note");
            assertNotNull(node, "Orders should show the hardware reason without a hover");
            Label label = (Label) node;
            assertTrue(label.isVisible(), "the hardware reason should be visible");
            return label.getText();
        });
        assertNotNull(note);
        assertFalse(note.isBlank());
    }

    private static List<String> namingProblems(javafx.scene.Parent root, ViewId view) {
        return namingProblems(root, view.name());
    }

    private static List<String> namingProblems(javafx.scene.Parent root, String where) {
        Set<Node> labelled = new HashSet<>();
        for (Node node : root.lookupAll("*")) {
            if (node instanceof Label label && label.getLabelFor() != null) {
                labelled.add(label.getLabelFor());
            }
        }
        List<String> problems = new java.util.ArrayList<>();
        for (Node node : root.lookupAll("*")) {
            if (node instanceof TextInputControl || node instanceof ComboBoxBase
                    || node instanceof Spinner || node instanceof DatePicker) {
                if (insideInputPart(node)) {
                    continue;
                }
                boolean named = labelled.contains(node)
                        || (node.getAccessibleText() != null && !node.getAccessibleText().isBlank());
                if (!named) {
                    problems.add(where + ": " + node.getClass().getSimpleName()
                            + " has no label and no accessible text");
                }
            }
            if (node instanceof Label label
                    && (label.getStyleClass().contains("chip")
                    || label.getStyleClass().contains("status-chip"))) {
                if (label.getAccessibleText() == null || label.getAccessibleText().isBlank()) {
                    problems.add(where + ": chip '" + label.getText()
                            + "' has no accessible text");
                }
            }
        }
        return problems;
    }

    private static boolean insideInputPart(Node node) {
        for (Node parent = node.getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof Spinner || parent instanceof ComboBoxBase
                    || parent instanceof DatePicker) {
                return true;
            }
        }
        return false;
    }

    private static Holder shell() throws Exception {
        Shell[] shell = new Shell[1];
        Scene[] scene = new Scene[1];
        onFx(() -> {
            Fonts.load();
            shell[0] = new Shell(new Strings(Locale.ENGLISH), menuService(), cashService(),
                    mock(OrderService.class), mock(PaymentService.class),
                    com.progyan.tiffinly.reports.ReportFixtures.service(),
                    mock(PrintService.class), mock(AnnouncementService.class),
                    new CustomerBoardState(), new OrderStatusUpdates(),
                    mock(com.progyan.tiffinly.backup.BackupService.class), settingsService());
            scene[0] = new Scene(shell[0].node(), 1024, 700);
            scene[0].getStylesheets().add(
                    AccessibilityTest.class.getResource("/ui/app.css").toExternalForm());
            scene[0].getRoot().applyCss();
            scene[0].getRoot().layout();
        });
        Thread.sleep(600);
        return new Holder(shell[0], scene[0]);
    }

    private static MenuService menuService() {
        MenuService menu = mock(MenuService.class);
        when(menu.categories(false)).thenReturn(List.of(SNACKS));
        when(menu.categories(true)).thenReturn(List.of(SNACKS));
        when(menu.items(false)).thenReturn(List.of(MOMO, TEA));
        when(menu.items(true)).thenReturn(List.of(MOMO, TEA));
        return menu;
    }

    private static CashService cashService() {
        CashService cash = mock(CashService.class);
        when(cash.currentSession()).thenReturn(java.util.Optional.empty());
        return cash;
    }

    private static SettingsService settingsService() {
        SettingsService settings = mock(SettingsService.class);
        when(settings.current()).thenReturn(SETTINGS);
        when(settings.reduceMotion()).thenReturn(false);
        return settings;
    }

    private record Holder(Shell shell, Scene scene) {
    }

    private static void onFx(ThrowingRunnable action) throws Exception {
        onFxValue(() -> {
            action.run();
            return null;
        });
    }

    private static <T> T onFxValue(ThrowingSupplier<T> action) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<T> value = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Platform.runLater(() -> {
            try {
                value.set(action.get());
            } catch (Throwable throwable) {
                failure.set(throwable);
            } finally {
                done.countDown();
            }
        });
        assertTrue(done.await(20, TimeUnit.SECONDS), "FX task did not finish");
        if (failure.get() != null) {
            if (failure.get() instanceof AssertionError error) {
                throw error;
            }
            throw new AssertionError(failure.get());
        }
        return value.get();
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    @FunctionalInterface
    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }
}
