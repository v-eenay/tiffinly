package com.progyan.tiffinly.ui.screen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.hardware.audio.AnnouncementService;
import com.progyan.tiffinly.hardware.printer.PrintService;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderCommand;
import com.progyan.tiffinly.orders.OrderLineRequest;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.orders.PaymentStatus;
import com.progyan.tiffinly.payments.PaymentMethod;
import com.progyan.tiffinly.payments.PaymentService;
import com.progyan.tiffinly.ui.i18n.Strings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The Orders actions against the real services and a real database: a refund and a
 * second payment move the order and the ledger, and an action without an open cash
 * session is refused without touching the order.
 */
@SpringBootTest
class OrdersViewServicesTest {

    private static final Path DATA_DIR = tempDirectory();

    @DynamicPropertySource
    static void dataDirectory(DynamicPropertyRegistry registry) {
        registry.add("tiffinly.data-dir", DATA_DIR::toString);
    }

    @Autowired
    OrderService orders;

    @Autowired
    PaymentService payments;

    @Autowired
    CashService cash;

    @Autowired
    MenuService menu;

    @Autowired
    PrintService printer;

    @Autowired
    AnnouncementService announcements;

    @Autowired
    JdbcTemplate jdbc;

    private String momo;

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

    @BeforeEach
    void reset() {
        jdbc.update("DELETE FROM refunds");
        jdbc.update("DELETE FROM payments");
        jdbc.update("DELETE FROM print_jobs");
        jdbc.update("DELETE FROM order_status_history");
        jdbc.update("DELETE FROM order_items");
        jdbc.update("DELETE FROM orders");
        jdbc.update("DELETE FROM daily_tokens");
        jdbc.update("DELETE FROM cash_sessions");
        jdbc.update("DELETE FROM audit_logs");
        jdbc.update("DELETE FROM menu_items");
        jdbc.update("DELETE FROM categories");

        String snacks = menu.createCategory("Snacks");
        momo = menu.createItem(snacks, "Momo", 8000);
        cash.open(10000);
    }

    @Test
    void aRefundAndANewPaymentMoveTheOrderAndTheLedger() throws Exception {
        Order paid = save(PaymentMethod.CASH);
        OrdersView view = open();
        awaitFx("the paid order loads", () -> table(view).getItems().size() == 1);

        onFx(() -> view.refund(row(view), "wrong item"));
        awaitOrder("the refund is saved", paid.id(),
                reread -> reread.paymentStatus() == PaymentStatus.REFUNDED);

        assertThat(payments.refunds(paid.id())).hasSize(1);
        assertThat(payments.refunds(paid.id()).getFirst().reason()).isEqualTo("wrong item");
        awaitFx("the row shows the refund",
                () -> row(view).paymentStatus() == PaymentStatus.REFUNDED);

        onFx(() -> view.pay(row(view), PaymentMethod.KHALTI, "kh-900"));
        awaitOrder("the second payment is saved", paid.id(),
                reread -> reread.paymentStatus() == PaymentStatus.PAID);

        assertThat(payments.payments(paid.id())).hasSize(2);
        assertThat(payments.activePayment(paid.id()).orElseThrow().method())
                .isEqualTo(PaymentMethod.KHALTI);
        awaitFx("the row shows the new payment",
                () -> row(view).paymentStatus() == PaymentStatus.PAID);
    }

    @Test
    void anActionWithoutAnOpenSessionKeepsTheOrderUnpaid() throws Exception {
        Order unpaid = save(null);
        cash.close(cash.currentSession().orElseThrow().id(), 10000, null);

        OrdersView view = open();
        awaitFx("the unpaid order loads", () -> table(view).getItems().size() == 1);
        onFx(() -> view.pay(row(view), PaymentMethod.CASH, null));

        awaitFx("the session warning shows", () ->
                noticeText(view).contains("Open the cash session first."));
        assertThat(orders.order(unpaid.id()).paymentStatus())
                .isEqualTo(PaymentStatus.UNPAID);
        assertThat(payments.payments(unpaid.id())).isEmpty();
    }

    // --- harness --------------------------------------------------------------

    private Order save(PaymentMethod method) {
        return orders.createOrder(new OrderCommand(
                List.of(new OrderLineRequest(momo, 1)), null, method, null));
    }

    private OrdersView open() throws Exception {
        OrdersView[] holder = new OrdersView[1];
        onFx(() -> {
            OrdersView view = new OrdersView(new Strings(Locale.ENGLISH), orders, payments,
                    printer, announcements, PaymentMethod.CASH, () -> {});
            Scene scene = new Scene(view, 1024, 700);
            scene.getStylesheets().add(
                    OrdersViewServicesTest.class.getResource("/ui/app.css").toExternalForm());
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

    private static Order row(OrdersView view) {
        return table(view).getSelectionModel().getSelectedItem() != null
                ? table(view).getSelectionModel().getSelectedItem()
                : table(view).getItems().getFirst();
    }

    private static String noticeText(OrdersView view) {
        return ((Label) view.lookup(".notice-text")).getText();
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

    private static Path tempDirectory() {
        try {
            return Files.createDirectories(
                    Path.of("target", "orders-view-test", UUID.randomUUID().toString()));
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }

    /** The saved order reaches the expected state; read straight from the service. */
    private void awaitOrder(String what, String orderId,
                            java.util.function.Predicate<Order> condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            if (condition.test(orders.order(orderId))) {
                return;
            }
            Thread.sleep(25);
        }
        fail("not ready within 5s: " + what);
    }
}
