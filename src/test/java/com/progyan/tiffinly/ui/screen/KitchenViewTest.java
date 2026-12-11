package com.progyan.tiffinly.ui.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderLine;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.PaymentStatus;
import com.progyan.tiffinly.ui.i18n.Strings;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Kitchen on the saved orders: waiting cards only, and one guarded action per card. */
class KitchenViewTest {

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
    void showsPendingAndPreparingCardsOnly() throws Exception {
        OrderService orders = mock(OrderService.class);
        Order pending = order("o1", 1, OrderStatus.PENDING);
        Order preparing = order("o2", 2, OrderStatus.PREPARING);
        Order ready = order("o3", 3, OrderStatus.READY);
        when(orders.activeOrders()).thenReturn(List.of(pending, preparing, ready));

        KitchenView view = open(orders);

        awaitFx("the waiting cards load", () -> view.lookupAll(".kitchen-card").size() == 2);
        onFx(() -> assertEquals("2 waiting", subtitle(view),
                "ready orders leave the kitchen"));
    }

    @Test
    void aCardMovesTheOrderOnceAndTheCardLeaves() throws Exception {
        OrderService orders = mock(OrderService.class);
        Order pending = order("o1", 1, OrderStatus.PENDING);
        when(orders.activeOrders()).thenReturn(List.of(pending));

        KitchenView view = open(orders);
        awaitFx("the pending card loads", () -> view.lookupAll(".kitchen-card").size() == 1);

        // The reload after the action must see the order gone from the waiting list.
        when(orders.activeOrders()).thenReturn(List.of());
        onFx(() -> {
            Parent card = (Parent) view.lookupAll(".kitchen-card").iterator().next();
            ((Button) card.lookup(".kitchen-ready")).fire();
        });

        verify(orders, timeout(2000)).changeStatus("o1", OrderStatus.PENDING,
                OrderStatus.READY, null, false);
        awaitFx("the card leaves after the change", () -> view.lookupAll(".kitchen-card").isEmpty());
    }

    @Test
    void anEmptyKitchenSaysWhatToDoNext() throws Exception {
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of());

        KitchenView view = open(orders);
        awaitFx("the empty state loads", () -> view.lookupAll(".empty-title").stream()
                .map(node -> ((javafx.scene.control.Label) node).getText())
                .anyMatch("Kitchen is clear"::equals));
    }

    @Test
    void aFailedReadShowsAReasonAndARetryThatWorks() throws Exception {
        OrderService orders = mock(OrderService.class);
        org.mockito.Mockito.doThrow(new IllegalStateException("database is locked"))
                .when(orders).activeOrders();

        KitchenView view = open(orders);

        awaitFx("the failure names the reason", () -> view.lookup(".kitchen-retry") != null
                && view.lookup(".kitchen-retry").isVisible());
        awaitFx("the icon state replaces the cards", () -> view.lookupAll(".empty-title").stream()
                .map(node -> ((javafx.scene.control.Label) node).getText())
                .anyMatch("Kitchen did not load"::equals));

        org.mockito.Mockito.doReturn(List.of(order("o1", 1, OrderStatus.PENDING)))
                .when(orders).activeOrders();
        onFx(() -> ((Button) view.lookup(".kitchen-retry")).fire());

        awaitFx("the retry loads the cards", () -> view.lookupAll(".kitchen-card").size() == 1);
    }

    @Test
    void aWideBoardFillsTheRowWithBigCards() throws Exception {
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of(
                order("o1", 1, OrderStatus.PENDING),
                order("o2", 2, OrderStatus.PREPARING)));

        KitchenView view = open(orders, 1920, 1080);
        awaitFx("the two cards load", () -> view.lookupAll(".kitchen-card").size() == 2);

        onFx(() -> {
            view.applyCss();
            view.layout();
            javafx.scene.layout.TilePane grid =
                    (javafx.scene.layout.TilePane) view.lookup(".kitchen-grid");
            double board = grid.getWidth();
            assertTrue(board > 1500, "the test board spans the 1920 window: " + board);
            for (var node : view.lookupAll(".kitchen-card")) {
                javafx.scene.layout.Region card = (javafx.scene.layout.Region) node;
                assertTrue(card.getWidth() > board * 0.45, "two cards share the row, not one"
                        + " narrow column: " + card.getWidth() + " of " + board);
                assertTrue(card.getHeight() > 250,
                        "a wide card grows down to use the depth of the board");
            }
        });
    }

    @Test
    void sevenCardsMakeTwoEvenRows() throws Exception {
        OrderService orders = mock(OrderService.class);
        List<Order> seven = java.util.stream.IntStream.rangeClosed(1, 7)
                .mapToObj(token -> order("o" + token, token, OrderStatus.PENDING))
                .toList();
        when(orders.activeOrders()).thenReturn(seven);

        KitchenView view = open(orders, 1920, 1080);
        awaitFx("the seven cards load", () -> view.lookupAll(".kitchen-card").size() == 7);

        onFx(() -> {
            view.applyCss();
            view.layout();
            javafx.scene.layout.TilePane grid =
                    (javafx.scene.layout.TilePane) view.lookup(".kitchen-grid");
            assertEquals(4, grid.getPrefColumns(),
                    "7 cards take 4 and 3, not 6 and a lonely one");
        });
    }

    @Test
    void aLongOrderIsNeverClippedOnAWideBoard() throws Exception {
        OrderService orders = mock(OrderService.class);
        java.util.List<OrderLine> lines = java.util.stream.IntStream.rangeClosed(1, 9)
                .mapToObj(n -> new OrderLine("l" + n, "i" + n, "Veg Momo " + n, 8000, 1, 8000))
                .toList();
        when(orders.activeOrders()).thenReturn(List.of(new Order("o1", LocalDate.of(2026, 12, 10),
                1, "ORD-20261210-00001", OrderStatus.PENDING, PaymentStatus.PAID, 72000, null,
                "s1", "2026-12-10T09:00:00+05:45", "2026-12-10T09:00:00+05:45", null, null, null,
                lines)));

        KitchenView view = open(orders, 1920, 1080);
        awaitFx("the long card loads", () -> view.lookupAll(".kitchen-card").size() == 1);

        onFx(() -> {
            view.applyCss();
            view.layout();
            javafx.scene.layout.Region card =
                    (javafx.scene.layout.Region) view.lookup(".kitchen-card");
            assertEquals(9, card.lookupAll(".kitchen-line").size(),
                    "every item gets its own line");
            double cardBottom = card.localToScene(card.getBoundsInLocal()).getMaxY();
            for (var node : card.lookupAll(".kitchen-line")) {
                javafx.scene.layout.Region row = (javafx.scene.layout.Region) node;
                double bottom = row.localToScene(row.getBoundsInLocal()).getMaxY();
                assertTrue(bottom <= cardBottom + 0.5,
                        "a wide card grows with its order, so no line is clipped");
            }
        });
    }

    private static String subtitle(KitchenView view) {
        return ((javafx.scene.control.Label) view.lookup(".view-subtitle")).getText();
    }

    private static Order order(String id, int token, OrderStatus status) {
        return new Order(id, LocalDate.of(2026, 12, 10), token,
                "ORD-20261210-%05d".formatted(token), status, PaymentStatus.PAID, 8000, null,
                "s1", "2026-12-10T09:00:00+05:45", "2026-12-10T09:00:00+05:45", null, null,
                null,
                List.of(new OrderLine(id + "-l1", "i1", "Veg Momo", 8000, 1, 8000)));
    }

    private KitchenView open(OrderService orders) throws Exception {
        return open(orders, 1024, 700);
    }

    private KitchenView open(OrderService orders, int width, int height) throws Exception {
        KitchenView[] holder = new KitchenView[1];
        onFx(() -> {
            KitchenView view = new KitchenView(new Strings(Locale.ENGLISH), orders);
            Scene scene = new Scene(view, width, height);
            scene.getStylesheets().add(
                    KitchenViewTest.class.getResource("/ui/app.css").toExternalForm());
            view.applyCss();
            view.layout();
            holder[0] = view;
        });
        return holder[0];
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
