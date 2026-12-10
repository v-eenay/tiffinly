package com.progyan.tiffinly.ui.style;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.cash.CashSession;
import com.progyan.tiffinly.menu.Category;
import com.progyan.tiffinly.menu.MenuItem;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.hardware.audio.AnnouncementService;
import com.progyan.tiffinly.hardware.printer.PrintService;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.payments.PaymentService;
import com.progyan.tiffinly.settings.PaymentMode;
import com.progyan.tiffinly.settings.ReceiptMode;
import com.progyan.tiffinly.settings.SettingsService;
import com.progyan.tiffinly.settings.SettingsSnapshot;
import com.progyan.tiffinly.ui.board.ReadyBoardState;
import com.progyan.tiffinly.ui.demo.DemoStore;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.shell.Shell;
import com.progyan.tiffinly.ui.shell.ViewId;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The control contract from the premium plan: every button carries the base
 * {@code button} style, every text field carries {@code text-field}, every toggle
 * belongs to a known component family, and the stylesheet defines a focus state for
 * each family.
 *
 * <p>The test walks the real shell, so a plain {@code new Button()} added to any
 * screen fails here instead of reaching a demo.
 */
class StyleContractTest {

    private static final Category SNACKS = new Category("c1", "Snacks", 0, true, false);
    private static final MenuItem MOMO =
            new MenuItem("i1", "c1", "Veg Momo", 8000, 0, true, false);
    private static final CashSession SESSION = new CashSession("s1", LocalDate.of(2026, 12, 8),
            "2026-12-08T09:15:00+05:45", "u1", 100000, null, null, null, null, null, null);
    private static final SettingsSnapshot SETTINGS = new SettingsSnapshot(
            "Tiffinly Canteen", LocalTime.of(3, 30), ReceiptMode.DETAILED, "Thank you",
            PaymentMode.CASH, true, false, 12, "D:/backups", 30);

    private static final List<String> TOGGLE_FAMILIES = List.of(
            "category-button", "filter-button", "pay-button", "nav-button", "lang-button");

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
    void everyControlInEveryScreenUsesTheSharedStyle() throws Exception {
        Scene[] scene = new Scene[1];
        Shell[] shell = new Shell[1];
        onFx(() -> {
            shell[0] = new Shell(new Strings(Locale.ENGLISH), menuService(), cashService(),
                    mock(OrderService.class), mock(PaymentService.class),
                    com.progyan.tiffinly.reports.ReportFixtures.service(),
                    mock(PrintService.class), mock(AnnouncementService.class),
                    new ReadyBoardState(), demoStore(), settingsService());
            scene[0] = new Scene(shell[0].node(), 1024, 700);
            scene[0].getStylesheets().add(
                    StyleContractTest.class.getResource("/ui/app.css").toExternalForm());
            scene[0].getRoot().applyCss();
            scene[0].getRoot().layout();
        });

        for (ViewId id : ViewId.values()) {
            List<String> problems = onFxValue(() -> {
                shell[0].select(id);
                scene[0].getRoot().applyCss();
                scene[0].getRoot().layout();
                return problems(scene[0].getRoot(), id);
            });
            assertTrue(problems.isEmpty(), "screen " + id + ":\n" + String.join("\n", problems));
        }
    }

    @Test
    void theStylesheetDefinesAFocusStateForEveryFamily() throws Exception {
        String css = Files.readString(Path.of("src", "main", "resources", "ui", "app.css"));
        for (String selector : List.of(
                ".button:focused", ".category-button:focused", ".item-button:focused",
                ".filter-button:focused", ".pay-button:focused", ".nav-button:focused",
                ".lang-button:focused", ".text-field:focused", ".choice-box:focused",
                ".spinner:focused", ".check-box:focused", ".table-view:focused")) {
            assertTrue(css.contains(selector), "app.css is missing the focus rule " + selector);
        }
    }

    private static List<String> problems(Node root, ViewId screen) {
        List<String> problems = new ArrayList<>();
        for (Node node : root.lookupAll("*")) {
            if (node instanceof Button button && !(node instanceof ToggleButton)) {
                if (button.getStyleClass().contains("arrow-button")) {
                    continue; // the DatePicker's own arrow, not a screen action
                }
                if (!button.getStyleClass().contains("button")) {
                    problems.add(screen + ": Button \"" + button.getText() + "\" has "
                            + button.getStyleClass());
                }
            }
            if (node instanceof TextField field
                    && !field.getStyleClass().contains("text-field")) {
                problems.add(screen + ": TextField \"" + field.getPromptText() + "\" has "
                        + field.getStyleClass());
            }
            if (node instanceof ToggleButton toggle
                    && toggle.getStyleClass().stream().noneMatch(TOGGLE_FAMILIES::contains)) {
                problems.add(screen + ": ToggleButton \"" + toggle.getText() + "\" has "
                        + toggle.getStyleClass());
            }
        }
        return problems;
    }

    private static MenuService menuService() {
        MenuService menu = mock(MenuService.class);
        when(menu.categories(false)).thenReturn(List.of(SNACKS));
        when(menu.categories(true)).thenReturn(List.of(SNACKS));
        when(menu.items(false)).thenReturn(List.of(MOMO));
        when(menu.items(true)).thenReturn(List.of(MOMO));
        return menu;
    }

    private static CashService cashService() {
        CashService cash = mock(CashService.class);
        when(cash.currentSession()).thenReturn(java.util.Optional.of(SESSION));
        return cash;
    }

    private static SettingsService settingsService() {
        SettingsService settings = mock(SettingsService.class);
        when(settings.current()).thenReturn(SETTINGS);
        return settings;
    }

    private static DemoStore demoStore() throws Exception {
        Path dir = Files.createDirectories(
                Path.of("target", "style-contract", UUID.randomUUID().toString()));
        return new DemoStore(dir.resolve("demo-state.tsv"), Clock.systemDefaultZone());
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
        Throwable[] failure = new Throwable[1];
        Platform.runLater(() -> {
            try {
                value.set(action.get());
            } catch (Throwable throwable) {
                failure[0] = throwable;
            } finally {
                done.countDown();
            }
        });
        assertTrue(done.await(20, TimeUnit.SECONDS), "FX task did not finish");
        if (failure[0] != null) {
            throw new AssertionError(failure[0]);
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
