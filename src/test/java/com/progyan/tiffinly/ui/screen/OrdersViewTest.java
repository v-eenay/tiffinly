package com.progyan.tiffinly.ui.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.progyan.tiffinly.hardware.audio.AnnouncementService;
import com.progyan.tiffinly.hardware.printer.PrintService;
import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderLine;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.PaymentStatus;
import com.progyan.tiffinly.payments.PaymentException;
import com.progyan.tiffinly.payments.PaymentMethod;
import com.progyan.tiffinly.payments.PaymentService;
import com.progyan.tiffinly.ui.i18n.Strings;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Orders on the saved orders: list, filter, search, pay, refund, announce and reprint. */
class OrdersViewTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 10);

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
        Order first = order("o1", 1, OrderStatus.PENDING, PaymentStatus.PAID);
        Order second = order("o2", 2, OrderStatus.READY, PaymentStatus.UNPAID);
        Order third = order("o3", 3, OrderStatus.PENDING, PaymentStatus.PAID);
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of(first, second, third));

        OrdersView view = open(orders, mock(PaymentService.class));

        awaitFx("the active orders load", () -> table(view).getItems().size() == 3);
        onFx(() -> {
            assertEquals("003", tokenOf(table(view).getItems().getFirst()),
                    "newest order first");
            assertEquals(3, contextActive(view), "the context line counts the rows");
        });

        onFx(() -> filter(view, 3).fire());
        onFx(() -> {
            assertEquals(1, table(view).getItems().size(), "the Ready filter keeps ready orders");
            assertEquals("o2", ((Order) table(view).getItems().getFirst()).id());
        });

        onFx(() -> filter(view, 0).fire());
        onFx(() -> search(view).setText(first.orderNo()));
        onFx(() -> assertEquals(1, table(view).getItems().size(),
                "the order-number search narrows the list"));

        onFx(() -> search(view).setText("002"));
        onFx(() -> {
            assertEquals(1, table(view).getItems().size(), "the token search works too");
            assertEquals("o2", ((Order) table(view).getItems().getFirst()).id());
        });
    }

    @Test
    void payMovesAnUnpaidOrderThroughThePaymentService() throws Exception {
        Order unpaid = order("o1", 1, OrderStatus.PENDING, PaymentStatus.UNPAID);
        Order paid = order("o1", 1, OrderStatus.PENDING, PaymentStatus.PAID);
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of(unpaid));
        PaymentService payments = mock(PaymentService.class);

        OrdersView view = open(orders, payments);
        awaitFx("the unpaid order loads", () -> table(view).getItems().size() == 1);
        onFx(() -> {
            table(view).getSelectionModel().select(0);
            assertFalse(((Button) view.lookup(".pay-order")).isDisabled(),
                    "an unpaid order can be paid");
            assertTrue(((Button) view.lookup(".refund-order")).isDisabled(),
                    "an unpaid order cannot be refunded");
            view.pay((Order) table(view).getItems().getFirst(),
                    PaymentMethod.FONEPAY, "tx-42");
        });

        verify(payments, timeout(2000)).pay("o1", PaymentMethod.FONEPAY, "tx-42");

        when(orders.activeOrders()).thenReturn(List.of(paid));
        onFx(view::refresh);
        awaitFx("the row shows the paid state", () -> {
            Order row = (Order) table(view).getItems().getFirst();
            return row.paymentStatus() == PaymentStatus.PAID;
        });
        onFx(() -> {
            assertTrue(((Button) view.lookup(".pay-order")).isDisabled(),
                    "a paid order has no Pay action");
            assertFalse(((Button) view.lookup(".refund-order")).isDisabled(),
                    "a paid order can be refunded");
        });
    }

    @Test
    void refundPassesTheReasonAndExplainsAMissingSession() throws Exception {
        Order paid = order("o1", 1, OrderStatus.READY, PaymentStatus.PAID);
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of(paid));
        PaymentService payments = mock(PaymentService.class);
        when(payments.refund(anyString(), anyString())).thenThrow(
                new PaymentException(PaymentException.Reason.SESSION_REQUIRED));

        OrdersView view = open(orders, payments);
        awaitFx("the paid order loads", () -> table(view).getItems().size() == 1);
        onFx(() -> view.refund((Order) table(view).getItems().getFirst(), "wrong item"));

        verify(payments, timeout(2000)).refund("o1", "wrong item");
        awaitFx("the session error shows", () ->
                noticeText(view).contains("Open the cash session first."));
    }

    @Test
    void announceQueuesTheTokenOfAReadyOrderOnly() throws Exception {
        Order pending = order("o1", 1, OrderStatus.PENDING, PaymentStatus.PAID);
        Order ready = order("o2", 2, OrderStatus.READY, PaymentStatus.PAID);
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of(pending, ready));
        AnnouncementService announcements = mock(AnnouncementService.class);

        OrdersView view = open(orders, mock(PaymentService.class), announcements);
        awaitFx("both orders load", () -> table(view).getItems().size() == 2);
        onFx(() -> {
            table(view).getSelectionModel().select(0);
            assertEquals("002", tokenOf(table(view).getSelectionModel().getSelectedItem()));
            Button announce = (Button) view.lookup(".announce-order");
            assertFalse(announce.isDisabled(), "a ready order can be announced");
            announce.fire();
        });
        verify(announcements, timeout(2000)).announce(2);

        onFx(() -> {
            table(view).getSelectionModel().select(1);
            assertTrue(((Button) view.lookup(".announce-order")).isDisabled(),
                    "a pending order is not announced");
        });
        verify(announcements, never()).repeat();
    }

    @Test
    void markReadyUsesOneGuardedChange() throws Exception {
        Order pending = order("o1", 1, OrderStatus.PENDING, PaymentStatus.PAID);
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of(pending));

        OrdersView view = open(orders, mock(PaymentService.class));
        awaitFx("the pending order loads", () -> table(view).getItems().size() == 1);
        onFx(() -> {
            table(view).getSelectionModel().select(0);
            ((Button) view.lookup(".mark-ready")).fire();
        });

        verify(orders, timeout(2000)).changeStatus("o1", OrderStatus.PENDING,
                OrderStatus.READY, null, false);
        awaitFx("the ready notice shows", () -> noticeText(view).contains("Order 001 is ready."));
    }

    @Test
    void theEmptyStateExplainsTheNextStepAndTheFilteredStateSaysWhy() throws Exception {
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of());
        OrdersView view = open(orders, mock(PaymentService.class));

        awaitFx("the empty state shows", () -> emptyText(view).equals("No active orders"));

        Order ready = order("o1", 1, OrderStatus.READY, PaymentStatus.PAID);
        when(orders.activeOrders()).thenReturn(List.of(ready));
        onFx(view::refresh);
        awaitFx("the ready order loads", () -> table(view).getItems().size() == 1);
        onFx(() -> filter(view, 1).fire());

        onFx(() -> assertEquals("No matches", emptyText(view),
                "with orders elsewhere, the empty state names the filter as the cause"));
    }

    @Test
    void aFailedLoadOffersARetryThatReadsTheListAgain() throws Exception {
        OrderService orders = mock(OrderService.class);
        org.mockito.Mockito.doThrow(new IllegalStateException("database is locked"))
                .when(orders).activeOrders();

        OrdersView view = open(orders, mock(PaymentService.class));

        awaitFx("the failure lands", () -> emptyText(view).equals("Orders did not load"));

        org.mockito.Mockito.doReturn(
                List.of(order("o1", 1, OrderStatus.PENDING, PaymentStatus.PAID)))
                .when(orders).activeOrders();
        onFx(() -> ((Button) retryOf(view)).fire());

        awaitFx("the retry loads the list", () -> table(view).getItems().size() == 1);
    }

    @Test
    void showsAPersistentBannerWhenAPrintFailed() throws Exception {
        PrintService printService = mock(PrintService.class);
        when(printService.hasFailures()).thenReturn(true);
        when(printService.failedOrderCount()).thenReturn(2);
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of());

        OrdersView view = open(orders, mock(PaymentService.class), printService,
                mock(AnnouncementService.class));

        onFx(() -> {
            Label banner = (Label) view.lookup(".print-banner");
            assertTrue(banner.isVisible(), "the failure banner stays on screen");
            assertTrue(banner.getText().contains("2"), banner.getText());
        });
    }

    @Test
    void ctrlPQueuesTheReprintOfTheSelectedOrder() throws Exception {
        PrintService printService = mock(PrintService.class);
        Order order = order("o1", 1, OrderStatus.READY, PaymentStatus.PAID);
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of(order));

        OrdersView view = open(orders, mock(PaymentService.class), printService,
                mock(AnnouncementService.class));
        awaitFx("the order loads", () -> table(view).getItems().size() == 1);

        onFx(() -> {
            view.reprintFromKeyboard();
            table(view).getSelectionModel().select(0);
            view.reprintFromKeyboard();
        });

        verify(printService, timeout(2000)).reprint("o1");
        verify(printService, org.mockito.Mockito.times(1)).reprint("o1");
    }

    @Test
    void reprintQueuesAJobForTheSelectedOrder() throws Exception {
        PrintService printService = mock(PrintService.class);
        Order order = order("o1", 1, OrderStatus.READY, PaymentStatus.PAID);
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of(order));

        OrdersView view = open(orders, mock(PaymentService.class), printService,
                mock(AnnouncementService.class));
        awaitFx("the order loads", () -> table(view).getItems().size() == 1);

        onFx(() -> {
            table(view).getSelectionModel().select(0);
            Button reprint = (Button) view.lookup(".reprint-order");
            assertFalse(reprint.isDisabled(), "a selected order can be reprinted");
            reprint.fire();
        });

        verify(printService, timeout(2000)).reprint("o1");
    }

    // --- fixtures -------------------------------------------------------------

    /** An active order with one line; the total is the line total. */
    static Order order(String id, int token, OrderStatus status, PaymentStatus payment) {
        long total = 8000L * token;
        return new Order(id, DAY, token, "ORD-20261210-%05d".formatted(token), status, payment,
                total, null, "session-1", "2026-12-10T09:00:00+05:45",
                "2026-12-10T09:00:00+05:45", null, null, null,
                List.of(new OrderLine(id + "-l1", "i1", "Veg Momo", 8000, token, total)));
    }

    static String tokenOf(Object order) {
        return "%03d".formatted(((Order) order).tokenNo());
    }

    private static javafx.scene.Node retryOf(OrdersView view) {
        javafx.scene.layout.VBox box =
                (javafx.scene.layout.VBox) table(view).getPlaceholder();
        return box.lookup(".orders-retry");
    }

    private static String emptyText(OrdersView view) {
        if (!(table(view).getPlaceholder() instanceof javafx.scene.layout.VBox box)) {
            return "";
        }
        Label title = (Label) box.lookup(".empty-title");
        return title == null ? "" : title.getText();
    }

    private static String noticeText(OrdersView view) {
        return ((Label) view.lookup(".notice-text")).getText();
    }

    private static int contextActive(OrdersView view) {
        Supplier<String> text = () -> ((Label) view.lookup(".view-subtitle")).getText();
        String value = text.get();
        return Integer.parseInt(value.replaceAll("\\D+", ""));
    }

    private OrdersView open(OrderService orders, PaymentService payments) throws Exception {
        return open(orders, payments, mock(PrintService.class), mock(AnnouncementService.class));
    }

    private OrdersView open(OrderService orders, PaymentService payments,
                            AnnouncementService announcements) throws Exception {
        return open(orders, payments, mock(PrintService.class), announcements);
    }

    private OrdersView open(OrderService orders, PaymentService payments,
                            PrintService printService, AnnouncementService announcements)
            throws Exception {
        OrdersView[] holder = new OrdersView[1];
        onFx(() -> {
            OrdersView view = new OrdersView(new Strings(Locale.ENGLISH), orders, payments,
                    printService, announcements, PaymentMethod.CASH, () -> {});
            Scene scene = new Scene(view, 1024, 700);
            scene.getStylesheets().add(
                    OrdersViewTest.class.getResource("/ui/app.css").toExternalForm());
            view.applyCss();
            view.layout();
            holder[0] = view;
        });
        return holder[0];
    }

    @SuppressWarnings("unchecked")
    private static TableView<Order> table(OrdersView view) {
        return (TableView<Order>) view.lookup(".orders-table");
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
