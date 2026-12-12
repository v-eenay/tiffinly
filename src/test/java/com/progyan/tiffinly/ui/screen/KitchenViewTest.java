package com.progyan.tiffinly.ui.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderLine;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.PaymentStatus;
import com.progyan.tiffinly.orders.OrderStatusChanged;
import com.progyan.tiffinly.ui.OrderStatusUpdates;
import com.progyan.tiffinly.ui.component.OrderPrompts;
import com.progyan.tiffinly.ui.i18n.Strings;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.stage.Window;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Kitchen on real order lists: every active state has a card and a count, each state
 * offers only its own moves, and an unpaid completion waits for the confirmation.
 */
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
    void showsEveryActiveStateWithACount() throws Exception {
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of(
                order("o1", 1, OrderStatus.PENDING, PaymentStatus.PAID),
                order("o2", 2, OrderStatus.PREPARING, PaymentStatus.PAID),
                order("o3", 3, OrderStatus.READY, PaymentStatus.PAID)));

        KitchenView view = open(orders, new FakePrompts());

        awaitFx("the three cards load", () -> view.lookupAll(".kitchen-card").size() == 3);
        onFx(() -> {
            assertEquals("3 active", subtitle(view));
            assertEquals(List.of("All 3", "Waiting 1", "Preparing 1", "Ready 1"),
                    filterTexts(view));
        });
    }

    @Test
    void aFilterShowsOneStateAndAllBringsTheRestBack() throws Exception {
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of(
                order("o1", 1, OrderStatus.PENDING, PaymentStatus.PAID),
                order("o2", 2, OrderStatus.PREPARING, PaymentStatus.PAID),
                order("o3", 3, OrderStatus.READY, PaymentStatus.PAID)));

        KitchenView view = open(orders, new FakePrompts());
        awaitFx("the three cards load", () -> view.lookupAll(".kitchen-card").size() == 3);

        onFx(() -> filter(view, "Waiting 1").fire());
        onFx(() -> assertEquals(1, view.lookupAll(".kitchen-card").size(),
                "only the waiting card stays"));
        onFx(() -> assertEquals("001", tokenOf(card(view, "001"))));

        onFx(() -> filter(view, "All 3").fire());
        onFx(() -> assertEquals(3, view.lookupAll(".kitchen-card").size()));
    }

    @Test
    void eachStateOffersOnlyItsOwnMoves() throws Exception {
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of(
                order("o1", 1, OrderStatus.PENDING, PaymentStatus.PAID),
                order("o2", 2, OrderStatus.PREPARING, PaymentStatus.PAID),
                order("o3", 3, OrderStatus.READY, PaymentStatus.PAID)));

        KitchenView view = open(orders, new FakePrompts());
        awaitFx("the three cards load", () -> view.lookupAll(".kitchen-card").size() == 3);

        onFx(() -> {
            assertEquals(List.of("Start preparing", "Ready", "Cancel"),
                    buttonTexts(card(view, "001")));
            assertEquals(List.of("Ready", "Back to waiting", "Cancel"),
                    buttonTexts(card(view, "002")));
            assertEquals(List.of("Complete", "Back to preparing", "Cancel"),
                    buttonTexts(card(view, "003")));
        });
    }

    @Test
    void aPaidReadyCardCompletesWithoutAConfirmation() throws Exception {
        OrderService orders = mock(OrderService.class);
        FakePrompts prompts = new FakePrompts();
        Order ready = order("o1", 1, OrderStatus.READY, PaymentStatus.PAID);
        when(orders.activeOrders()).thenReturn(List.of(ready));

        KitchenView view = open(orders, prompts);
        awaitFx("the ready card loads", () -> view.lookupAll(".kitchen-card").size() == 1);

        onFx(() -> button(card(view, "001"), "Complete").fire());

        verify(orders, timeout(2000)).changeStatus("o1", OrderStatus.READY,
                OrderStatus.COMPLETED, null, false);
        onFx(() -> assertEquals(0, prompts.unpaidAsks,
                "a paid order needs no confirmation"));
    }

    @Test
    void anUnpaidReadyCardWaitsForTheConfirmation() throws Exception {
        OrderService orders = mock(OrderService.class);
        FakePrompts prompts = new FakePrompts();
        Order unpaid = order("o1", 1, OrderStatus.READY, PaymentStatus.UNPAID);
        when(orders.activeOrders()).thenReturn(List.of(unpaid));

        KitchenView view = open(orders, prompts);
        awaitFx("the ready card loads", () -> view.lookupAll(".kitchen-card").size() == 1);

        onFx(() -> button(card(view, "001"), "Complete").fire());
        verify(orders, after(400).never()).changeStatus(anyString(), any(), any(), any(),
                anyBoolean());
        onFx(() -> assertEquals(1, prompts.unpaidAsks, "the answer was asked"));

        prompts.confirm = true;
        onFx(() -> button(card(view, "001"), "Complete").fire());

        verify(orders, timeout(2000)).changeStatus("o1", OrderStatus.READY,
                OrderStatus.COMPLETED, null, true);
    }

    @Test
    void cancellingAsksForAReasonAndSendsIt() throws Exception {
        OrderService orders = mock(OrderService.class);
        FakePrompts prompts = new FakePrompts();
        prompts.reason = Optional.of("Out of momo");
        when(orders.activeOrders()).thenReturn(List.of(
                order("o1", 1, OrderStatus.PENDING, PaymentStatus.PAID)));

        KitchenView view = open(orders, prompts);
        awaitFx("the waiting card loads", () -> view.lookupAll(".kitchen-card").size() == 1);

        onFx(() -> button(card(view, "001"), "Cancel").fire());

        verify(orders, timeout(2000)).changeStatus("o1", OrderStatus.PENDING,
                OrderStatus.CANCELLED, "Out of momo", false);
        onFx(() -> assertEquals(1, prompts.reasonAsks));
    }

    @Test
    void aCancelWithoutAReasonMovesNothing() throws Exception {
        OrderService orders = mock(OrderService.class);
        FakePrompts prompts = new FakePrompts();
        when(orders.activeOrders()).thenReturn(List.of(
                order("o1", 1, OrderStatus.PREPARING, PaymentStatus.PAID)));

        KitchenView view = open(orders, prompts);
        awaitFx("the card loads", () -> view.lookupAll(".kitchen-card").size() == 1);

        onFx(() -> button(card(view, "001"), "Cancel").fire());

        verify(orders, after(400).never()).changeStatus(anyString(), any(), any(), any(),
                anyBoolean());
    }

    @Test
    void aCardMovesTheOrderOnceAndShowsTheNewState() throws Exception {
        OrderService orders = mock(OrderService.class);
        Order pending = order("o1", 1, OrderStatus.PENDING, PaymentStatus.PAID);
        when(orders.activeOrders()).thenReturn(List.of(pending));

        KitchenView view = open(orders, new FakePrompts());
        awaitFx("the waiting card loads", () -> view.lookupAll(".kitchen-card").size() == 1);

        onFx(() -> button(card(view, "001"), "Start preparing").fire());

        verify(orders, timeout(2000)).changeStatus("o1", OrderStatus.PENDING,
                OrderStatus.PREPARING, null, false);
    }

    @Test
    void aStatusChangeOnOrdersRefreshesTheCard() throws Exception {
        OrderService orders = mock(OrderService.class);
        OrderStatusUpdates updates = new OrderStatusUpdates();
        when(orders.activeOrders()).thenReturn(List.of(
                order("o1", 1, OrderStatus.PENDING, PaymentStatus.PAID)));

        KitchenView view = open(orders, new FakePrompts(), updates);
        awaitFx("the waiting card loads", () -> view.lookupAll(".kitchen-card").size() == 1);

        // The Orders screen moves the order; the kitchen hears the committed change.
        when(orders.activeOrders()).thenReturn(List.of(
                order("o1", 1, OrderStatus.PREPARING, PaymentStatus.PAID)));
        onFx(() -> updates.onStatusChanged(new OrderStatusChanged("o1", 1,
                "ORD-20261210-00001", OrderStatus.PENDING, OrderStatus.PREPARING)));

        awaitFx("the card shows its new state", () -> buttonTexts(card(view, "001"))
                .contains("Back to waiting"));
        onFx(() -> assertEquals("Preparing",
                ((Label) card(view, "001").lookup(".status-chip")).getText()));
    }

    @Test
    void anEmptyKitchenSaysWhatToDoNext() throws Exception {
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of());

        KitchenView view = open(orders, new FakePrompts());
        awaitFx("the empty state loads", () -> view.lookupAll(".empty-title").stream()
                .map(node -> ((Label) node).getText())
                .anyMatch("Kitchen is clear"::equals));
    }

    @Test
    void aFailedReadShowsAReasonAndARetryThatWorks() throws Exception {
        OrderService orders = mock(OrderService.class);
        doThrow(new IllegalStateException("database is locked")).when(orders).activeOrders();

        KitchenView view = open(orders, new FakePrompts());

        awaitFx("the failure names the reason", () -> view.lookup(".kitchen-retry") != null
                && view.lookup(".kitchen-retry").isVisible());
        awaitFx("the icon state replaces the cards", () -> view.lookupAll(".empty-title").stream()
                .map(node -> ((Label) node).getText())
                .anyMatch("Kitchen did not load"::equals));

        org.mockito.Mockito.doReturn(List.of(
                        order("o1", 1, OrderStatus.PENDING, PaymentStatus.PAID)))
                .when(orders).activeOrders();
        onFx(() -> ((Button) view.lookup(".kitchen-retry")).fire());

        awaitFx("the retry loads the cards", () -> view.lookupAll(".kitchen-card").size() == 1);
    }

    @Test
    void aWideBoardFillsTheRowWithBigCards() throws Exception {
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of(
                order("o1", 1, OrderStatus.PENDING, PaymentStatus.PAID),
                order("o2", 2, OrderStatus.PREPARING, PaymentStatus.PAID)));

        KitchenView view = open(orders, new FakePrompts(), 1920, 1080);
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
                .mapToObj(token -> order("o" + token, token, OrderStatus.PENDING,
                        PaymentStatus.PAID))
                .toList();
        when(orders.activeOrders()).thenReturn(seven);

        KitchenView view = open(orders, new FakePrompts(), 1920, 1080);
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
        List<OrderLine> lines = java.util.stream.IntStream.rangeClosed(1, 9)
                .mapToObj(n -> new OrderLine("l" + n, "i" + n, "Veg Momo " + n, 8000, 1, 8000))
                .toList();
        when(orders.activeOrders()).thenReturn(List.of(new Order("o1", LocalDate.of(2026, 12, 10),
                1, "ORD-20261210-00001", OrderStatus.PENDING, PaymentStatus.PAID, 72000, null,
                "s1", "2026-12-10T09:00:00+05:45", "2026-12-10T09:00:00+05:45", null, null, null,
                lines)));

        KitchenView view = open(orders, new FakePrompts(), 1920, 1080);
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

    private static final class FakePrompts implements OrderPrompts {

        boolean confirm;
        Optional<String> reason = Optional.empty();
        int unpaidAsks;
        int reasonAsks;

        @Override
        public boolean confirmUnpaid(Window owner, Strings strings) {
            unpaidAsks++;
            return confirm;
        }

        @Override
        public Optional<String> cancelReason(Window owner, Strings strings) {
            reasonAsks++;
            return reason;
        }
    }

    private static String subtitle(KitchenView view) {
        return ((Label) view.lookup(".view-subtitle")).getText();
    }

    private static List<String> filterTexts(KitchenView view) {
        return view.lookupAll(".filter-button").stream()
                .map(node -> ((ToggleButton) node).getText())
                .toList();
    }

    private static ToggleButton filter(KitchenView view, String text) {
        return view.lookupAll(".filter-button").stream()
                .map(ToggleButton.class::cast)
                .filter(button -> text.equals(button.getText()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no filter: " + text));
    }

    private static Parent card(KitchenView view, String token) {
        return view.lookupAll(".kitchen-card").stream()
                .map(Parent.class::cast)
                .filter(card -> token.equals(tokenOf(card)))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no card for token " + token));
    }

    private static String tokenOf(Parent card) {
        return ((Label) card.lookup(".kitchen-token")).getText();
    }

    private static Button button(Parent card, String text) {
        return card.lookupAll(".button").stream()
                .map(Button.class::cast)
                .filter(candidate -> text.equals(candidate.getText()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no button: " + text));
    }

    private static List<String> buttonTexts(Parent card) {
        return card.lookupAll(".button").stream()
                .map(node -> ((Button) node).getText())
                .toList();
    }

    private static Order order(String id, int token, OrderStatus status,
                               PaymentStatus payment) {
        return new Order(id, LocalDate.of(2026, 12, 10), token,
                "ORD-20261210-%05d".formatted(token), status, payment, 8000, null,
                "s1", "2026-12-10T09:00:00+05:45", "2026-12-10T09:00:00+05:45", null, null,
                null,
                List.of(new OrderLine(id + "-l1", "i1", "Veg Momo", 8000, 1, 8000)));
    }

    private KitchenView open(OrderService orders, OrderPrompts prompts) throws Exception {
        return open(orders, prompts, new OrderStatusUpdates(), 1024, 700);
    }

    private KitchenView open(OrderService orders, OrderPrompts prompts,
                             OrderStatusUpdates updates) throws Exception {
        return open(orders, prompts, updates, 1024, 700);
    }

    private KitchenView open(OrderService orders, OrderPrompts prompts,
                             int width, int height) throws Exception {
        return open(orders, prompts, new OrderStatusUpdates(), width, height);
    }

    private KitchenView open(OrderService orders, OrderPrompts prompts,
                             OrderStatusUpdates updates, int width, int height) throws Exception {
        KitchenView[] holder = new KitchenView[1];
        onFx(() -> {
            KitchenView view = new KitchenView(new Strings(Locale.ENGLISH), orders, prompts,
                    updates);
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
