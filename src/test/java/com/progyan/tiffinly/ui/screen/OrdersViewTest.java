package com.progyan.tiffinly.ui.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.progyan.tiffinly.hardware.printer.PrintService;
import com.progyan.tiffinly.menu.MenuItem;
import com.progyan.tiffinly.ui.demo.DemoOrder;
import com.progyan.tiffinly.ui.demo.DemoPayment;
import com.progyan.tiffinly.ui.demo.DemoStatus;
import com.progyan.tiffinly.ui.demo.DemoStore;
import com.progyan.tiffinly.ui.i18n.Strings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Orders on demo state: active orders only, filter and search, and a real status action. */
class OrdersViewTest {

    private static final MenuItem MOMO = new MenuItem("i1", "c1", "Veg Momo", 8000, 0, true, false);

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
    void listsActiveOrdersAndFiltersAndSearches() throws Exception {
        DemoStore demo = store();
        DemoOrder pending = save(demo, DemoPayment.CASH);
        DemoOrder ready = save(demo, DemoPayment.CASH);
        demo.setStatus(ready.id(), DemoStatus.READY);
        DemoOrder cancelled = save(demo, DemoPayment.CASH);
        demo.setStatus(cancelled.id(), DemoStatus.CANCELLED);

        OrdersView view = open(demo);

        onFx(() -> {
            assertEquals(2, table(view).getItems().size(), "completed states are not active orders");
            assertEquals("002", ((DemoOrder) table(view).getItems().getFirst()).tokenLabel(),
                    "newest order first");
        });

        onFx(() -> filter(view, 3).fire());
        onFx(() -> {
            assertEquals(1, table(view).getItems().size(), "the Ready filter keeps ready orders");
            assertEquals(ready.id(), ((DemoOrder) table(view).getItems().getFirst()).id());
        });

        onFx(() -> filter(view, 0).fire());
        onFx(() -> search(view).setText(pending.orderNo()));
        onFx(() -> {
            assertEquals(1, table(view).getItems().size(), "the order-number search narrows the list");
            assertEquals(pending.id(), ((DemoOrder) table(view).getItems().getFirst()).id());
        });

        onFx(() -> search(view).setText(pending.tokenLabel()));
        onFx(() -> assertEquals(1, table(view).getItems().size(), "the token search works too"));
    }

    @Test
    void marksAnOrderReadyFromTheActionBarAndFollowsStoreChanges() throws Exception {
        DemoStore demo = store();
        DemoOrder order = save(demo, DemoPayment.CASH);
        OrdersView view = open(demo);

        onFx(() -> {
            table(view).getSelectionModel().select(0);
            Button ready = (Button) view.lookup(".mark-ready");
            assertFalse(ready.isDisabled(), "a pending order can be marked ready");
            assertTrue(((Button) view.lookup(".complete-order")).isDisabled(),
                    "only a ready order can be completed");
            ready.fire();
        });

        onFx(() -> assertEquals(DemoStatus.READY,
                demo.order(order.id()).orElseThrow().status()));

        save(demo, DemoPayment.CASH);
        awaitFx("second order appears through the store listener",
                () -> table(view).getItems().size() == 2);
    }

    @Test
    void theEmptyStateExplainsTheNextStepAndTheFilteredStateSaysWhy() throws Exception {
        DemoStore demo = store();
        OrdersView view = open(demo);

        onFx(() -> assertEquals("No active orders", emptyText(view)));

        DemoOrder order = save(demo, DemoPayment.CASH);
        demo.setStatus(order.id(), DemoStatus.READY);
        onFx(() -> filter(view, 1).fire());

        onFx(() -> assertEquals("No matches", emptyText(view),
                "with orders elsewhere, the empty state names the filter as the cause"));
    }

    @Test
    void showsAPersistentBannerWhenAPrintFailed() throws Exception {
        PrintService printService = mock(PrintService.class);
        when(printService.hasFailures()).thenReturn(true);
        when(printService.failedOrderCount()).thenReturn(2);

        OrdersView view = open(store(), printService);

        onFx(() -> {
            javafx.scene.control.Label banner =
                    (javafx.scene.control.Label) view.lookup(".print-banner");
            assertTrue(banner.isVisible(), "the failure banner stays on screen");
            assertTrue(banner.getText().contains("2"), banner.getText());
        });
    }

    @Test
    void reprintQueuesAJobForTheSelectedOrder() throws Exception {
        PrintService printService = mock(PrintService.class);
        DemoStore demo = store();
        DemoOrder order = save(demo, DemoPayment.CASH);
        OrdersView view = open(demo, printService);

        onFx(() -> {
            table(view).getSelectionModel().select(0);
            Button reprint = (Button) view.lookup(".reprint-order");
            assertFalse(reprint.isDisabled(), "a selected order can be reprinted");
            reprint.fire();
        });

        verify(printService, timeout(2000)).reprint(order.id());
    }

    private static String emptyText(OrdersView view) {
        javafx.scene.layout.VBox box =
                (javafx.scene.layout.VBox) table(view).getPlaceholder();
        return ((javafx.scene.control.Label) box.lookup(".empty-title")).getText();
    }

    // --- harness --------------------------------------------------------------

    private static DemoStore store() throws IOException {
        Path dir = Files.createDirectories(
                Path.of("target", "orders-test", UUID.randomUUID().toString()));
        return new DemoStore(dir.resolve("demo-state.tsv"), Clock.systemDefaultZone());
    }

    private static DemoOrder save(DemoStore demo, DemoPayment payment) {
        demo.adjust(MOMO, 1);
        return demo.save("session-1", payment);
    }

    private OrdersView open(DemoStore demo) throws Exception {
        return open(demo, mock(PrintService.class));
    }

    private OrdersView open(DemoStore demo, PrintService printService) throws Exception {
        OrdersView[] holder = new OrdersView[1];
        onFx(() -> {
            OrdersView view = new OrdersView(new Strings(Locale.ENGLISH), demo, printService,
                    () -> {});
            Scene scene = new Scene(view, 1024, 700);
            scene.getStylesheets().add(
                    OrdersViewTest.class.getResource("/ui/app.css").toExternalForm());
            view.applyCss();
            view.layout();
            holder[0] = view;
        });
        return holder[0];
    }

    private static TableView<?> table(OrdersView view) {
        return (TableView<?>) view.lookup(".orders-table");
    }

    private static TextField search(OrdersView view) {
        return (TextField) view.lookup(".order-search");
    }

    private static ToggleButton filter(OrdersView view, int index) {
        return (ToggleButton) view.lookupAll(".filter-button").toArray()[index];
    }

    private static void awaitFx(String what, BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            boolean[] result = new boolean[1];
            onFx(() -> result[0] = condition.getAsBoolean());
            if (result[0]) {
                return;
            }
            Thread.sleep(25);
        }
        fail("not ready within 5s: " + what);
    }

    private static void onFx(ThrowingRunnable action) throws Exception {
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
