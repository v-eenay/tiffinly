package com.progyan.tiffinly.ui.shell;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.hardware.audio.AnnouncementService;
import com.progyan.tiffinly.hardware.printer.PrintService;
import com.progyan.tiffinly.menu.Category;
import com.progyan.tiffinly.ui.OrderStatusUpdates;
import com.progyan.tiffinly.ui.board.CustomerBoardState;
import com.progyan.tiffinly.menu.MenuItem;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.payments.PaymentService;
import com.progyan.tiffinly.settings.PaymentMode;
import com.progyan.tiffinly.settings.ReceiptMode;
import com.progyan.tiffinly.settings.SettingsService;
import com.progyan.tiffinly.settings.SettingsSnapshot;
import com.progyan.tiffinly.ui.i18n.Strings;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Shell behavior: seven rail entries, one view swapped at a time, and labels
 * that follow the language switch.
 */
class ShellNavigationTest {

    @BeforeAll
    static void startToolkit() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        try {
            Platform.startup(started::countDown);
        } catch (IllegalStateException alreadyRunning) {
            started.countDown();
        }
        assertTrue(started.await(15, TimeUnit.SECONDS), "JavaFX toolkit did not start");
        Platform.setImplicitExit(false);
    }

    @Test
    void everyScreenIsReachableAndSwapsTheContentArea() throws Exception {
        onFxThread(() -> {
            Shell shell = shellWithScene(new Strings(Locale.ENGLISH));

            assertEquals(7, shell.node().lookupAll(".nav-button").size());

            for (ViewId id : ViewId.values()) {
                shell.select(id);
                assertEquals(id, shell.current());
                assertEquals(1, contentChildren(shell), "content should hold exactly one view");
            }
        });
    }

    @Test
    void switchingLanguageRelabelsTheRail() throws Exception {
        onFxThread(() -> {
            Strings strings = new Strings(Locale.ENGLISH);
            Shell shell = shellWithScene(strings);

            assertTrue(navLabels(shell).contains("Orders"), navLabels(shell).toString());
            assertEquals("Save order", strings.text("pos.save"));

            Label total = (Label) shell.node().lookup(".total-value");
            assertNotNull(total, "total should be on screen");
            assertEquals("Rs 0.00", total.getText());

            strings.setLocale(Locale.forLanguageTag("ne"));

            assertTrue(navLabels(shell).contains("अर्डरहरू"), navLabels(shell).toString());
            assertEquals("अर्डर सुरक्षित गर्नुहोस्", strings.text("pos.save"));
            assertEquals("रू 190.00", strings.money(19000));
            assertEquals("रू 0.00", total.getText(), "money on screen follows the language");
        });
    }

    @Test
    void installsTheSearchReprintAndAnnounceShortcuts() throws Exception {
        onFxThread(() -> {
            Shell shell = newShell(new Strings(Locale.ENGLISH));
            Scene scene = new Scene(shell.node(), 1024, 700);
            shell.installShortcuts(scene);

            for (String key : List.of("Shortcut+F", "Shortcut+P", "Shortcut+R")) {
                assertTrue(scene.getAccelerators().containsKey(
                        javafx.scene.input.KeyCombination.keyCombination(key)),
                        key + " should reach the Orders screen");
            }
        });
    }

    @Test
    void thePosScreenShowsTheSellableCatalog() throws Exception {
        MenuService menu = mock(MenuService.class);
        when(menu.categories(false)).thenReturn(List.of(
                new Category("c1", "Snacks", 0, true, false),
                new Category("c2", "Drinks", 1, false, false)));
        when(menu.items(false)).thenReturn(List.of(
                new MenuItem("i1", "c1", "Veg Momo", 8000, 0, true, false)));

        Shell[] shell = new Shell[1];
        onFxThread(() -> shell[0] = shellWithScene(new Strings(Locale.ENGLISH), menu));
        awaitFx(() -> shell[0].node().lookupAll(".category-button").size() == 1);

        onFxThread(() -> {
            assertEquals(ViewId.POS, shell[0].current());
            assertEquals("Snacks", ((ToggleButton) shell[0].node().lookup(".category-button")).getText(),
                    "the unavailable category has no tab");
            assertEquals(1, shell[0].node().lookupAll(".item-button").size());
            assertEquals(0, shell[0].node().lookupAll(".cart-line").size(), "the POS starts with an empty cart");
        });
    }

    private static void awaitFx(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            boolean[] ready = new boolean[1];
            onFxThread(() -> ready[0] = condition.getAsBoolean());
            if (ready[0]) {
                return;
            }
            Thread.sleep(25);
        }
        fail("the menu did not load within 5s");
    }

    /**
     * A shell attached to a scene and laid out, so skins exist: ScrollPane
     * content and Labeled graphics only join the graph once a skin is installed.
     */
    private static Shell shellWithScene(Strings strings) {
        return shellWithScene(strings, mock(MenuService.class));
    }

    private static Shell shellWithScene(Strings strings, MenuService menu) {
        Shell shell = newShell(strings, menu);
        Scene scene = new Scene(shell.node(), 1024, 700);
        scene.getStylesheets().add(
                ShellNavigationTest.class.getResource("/ui/app.css").toExternalForm());
        shell.node().applyCss();
        shell.node().layout();
        return shell;
    }

    private static Shell newShell(Strings strings) {
        return newShell(strings, mock(MenuService.class));
    }

    private static Shell newShell(Strings strings, MenuService menu) {
        return new Shell(strings, menu, mock(CashService.class),
                mock(OrderService.class), mock(PaymentService.class),
                com.progyan.tiffinly.reports.ReportFixtures.service(),
                mock(PrintService.class), mock(AnnouncementService.class),
                new CustomerBoardState(), new OrderStatusUpdates(),
                mock(com.progyan.tiffinly.backup.BackupService.class), settingsService());
    }

    private static SettingsService settingsService() {
        SettingsService settings = mock(SettingsService.class);
        when(settings.current()).thenReturn(new SettingsSnapshot(
                "Tiffinly Canteen", LocalTime.MIDNIGHT, ReceiptMode.DETAILED, "",
                PaymentMode.CASH, true, true, 12, 1, "backups", 30));
        return settings;
    }

    @Test
    void aMenuWriteShowsOnThePosGridWhenTheScreenIsShownAgain() throws Exception {
        MenuService menu = mock(MenuService.class);
        Category snacks = new Category("c1", "Snacks", 0, true, false);
        MenuItem momo = new MenuItem("i1", "c1", "Veg Momo", 8000, 0, true, false);
        MenuItem tea = new MenuItem("i2", "c1", "Masala Tea", 3000, 1, true, false);
        when(menu.categories(false)).thenReturn(List.of(snacks));
        when(menu.categories(true)).thenReturn(List.of(snacks));
        when(menu.items(false)).thenReturn(List.of(momo));
        when(menu.items(true)).thenReturn(List.of(momo));

        Shell[] holder = new Shell[1];
        onFxThread(() -> holder[0] = shellWithScene(new Strings(Locale.ENGLISH), menu));
        awaitFx("the catalogue loads",
                () -> holder[0].node().lookupAll(".item-button").size() == 1);

        // The Menu screen writes, then the catalogue grows.
        when(menu.items(false)).thenReturn(List.of(momo, tea));
        when(menu.items(true)).thenReturn(List.of(momo, tea));
        onFxThread(() -> holder[0].select(ViewId.MENU));
        onFxThread(() -> holder[0].select(ViewId.POS));

        awaitFx("the new product shows on POS",
                () -> holder[0].node().lookupAll(".item-button").size() == 2);
    }

    private static void awaitFx(String what, BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            boolean[] result = new boolean[1];
            onFxThread(() -> result[0] = condition.getAsBoolean());
            if (result[0]) {
                return;
            }
            Thread.sleep(25);
        }
        fail("not ready within 5s: " + what);
    }

    private static int contentChildren(Shell shell) {
        Node content = shell.node().lookup(".content");
        assertNotNull(content, "content area should exist");
        return ((Parent) content).getChildrenUnmodifiable().size();
    }

    private static List<String> navLabels(Shell shell) {
        return shell.node().lookupAll(".nav-label").stream()
                .map(node -> ((Label) node).getText())
                .toList();
    }

    private static void onFxThread(ThrowingRunnable action) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        Throwable[] failure = new Throwable[1];
        Platform.runLater(() -> {
            try {
                action.run();
            } catch (Throwable throwable) {
                failure[0] = throwable;
            } finally {
                done.countDown();
            }
        });
        assertTrue(done.await(15, TimeUnit.SECONDS), "FX task did not finish");
        if (failure[0] != null) {
            throw new AssertionError(failure[0]);
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
