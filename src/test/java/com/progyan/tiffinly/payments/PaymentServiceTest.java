package com.progyan.tiffinly.payments;

import static org.assertj.core.api.Assertions.assertThat;

import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.cash.CashSession;
import com.progyan.tiffinly.cash.ClosePreview;
import com.progyan.tiffinly.common.AppIdentity;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderCommand;
import com.progyan.tiffinly.orders.OrderLineRequest;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.PaymentStatus;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.ThrowableAssert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The payment and refund ledger against a real migrated database: full amounts from
 * the order, the open-session rule, the cancelled-order rule, append-only rows, the
 * cached status, concurrent guards and the cash expectation per session.
 */
@SpringBootTest
class PaymentServiceTest {

    private static final Path DATA_DIR = tempDirectory();

    @DynamicPropertySource
    static void dataDirectory(DynamicPropertyRegistry registry) {
        registry.add("tiffinly.data-dir", DATA_DIR::toString);
    }

    @Autowired
    PaymentService payments;

    @Autowired
    OrderService orders;

    @Autowired
    CashService cash;

    @Autowired
    MenuService menu;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppIdentity identity;

    private String snacks;
    private String momo;
    private String tea;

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

        snacks = menu.createCategory("Snacks");
        momo = menu.createItem(snacks, "Momo", 8000);
        tea = menu.createItem(snacks, "Tea", 3000);
        cash.open(10000);
    }

    @Test
    void paysTheFullOrderTotalAndAuditsIt() {
        Order order = create(momo, 1);

        Payment payment = payments.pay(order.id(), PaymentMethod.CASH, "   ");

        assertThat(payment.orderId()).isEqualTo(order.id());
        assertThat(payment.amountPaisa()).isEqualTo(order.totalPaisa()).isEqualTo(8000);
        assertThat(payment.method()).isEqualTo(PaymentMethod.CASH);
        assertThat(payment.reference()).isNull();
        assertThat(payment.cashSessionId())
                .isEqualTo(cash.currentSession().orElseThrow().id());
        assertThat(payment.createdBy()).isEqualTo(identity.actorId());

        assertThat(orders.order(order.id()).paymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(payments.payments(order.id())).singleElement()
                .isEqualTo(payment);
        assertThat(count("SELECT COUNT(*) FROM audit_logs"
                + " WHERE entity_type = 'PAYMENT' AND action = 'RECORD'")).isOne();
    }

    @Test
    void rejectsPaymentForACancelledOrderAnAlreadyPaidOrderAndAnUnknownOrder() {
        Order cancelled = create(momo, 1);
        orders.changeStatus(cancelled.id(), OrderStatus.PENDING, OrderStatus.CANCELLED,
                "customer left", false);
        assertThat(reasonOf(() -> payments.pay(cancelled.id(), PaymentMethod.CASH, null)))
                .isEqualTo(PaymentException.Reason.ORDER_CANCELLED);

        Order paid = create(momo, 1);
        payments.pay(paid.id(), PaymentMethod.CASH, null);
        assertThat(reasonOf(() -> payments.pay(paid.id(), PaymentMethod.CASH, null)))
                .isEqualTo(PaymentException.Reason.ALREADY_PAID);

        assertThat(reasonOf(() -> payments.pay("missing", PaymentMethod.CASH, null)))
                .isEqualTo(PaymentException.Reason.ORDER_NOT_FOUND);
        assertThat(reasonOf(() -> payments.pay(paid.id(), null, null)))
                .isEqualTo(PaymentException.Reason.METHOD_REQUIRED);

        assertThat(count("SELECT COUNT(*) FROM payments")).isOne();
    }

    @Test
    void paymentNeedsAnOpenSession() {
        Order order = create(momo, 1);
        CashSession session = cash.currentSession().orElseThrow();
        cash.close(session.id(), 10000, "");

        assertThat(reasonOf(() -> payments.pay(order.id(), PaymentMethod.CASH, null)))
                .isEqualTo(PaymentException.Reason.SESSION_REQUIRED);
        assertThat(count("SELECT COUNT(*) FROM payments")).isZero();
        assertThat(orders.order(order.id()).paymentStatus()).isEqualTo(PaymentStatus.UNPAID);
    }

    @Test
    void refundsTheActivePaymentWithItsMethodAndFullAmount() {
        Order order = create(momo, 1);
        Payment payment = payments.pay(order.id(), PaymentMethod.FONEPAY, "TXN-778");

        Refund refund = payments.refund(order.id(), "  item returned  ");

        assertThat(refund.paymentId()).isEqualTo(payment.id());
        assertThat(refund.orderId()).isEqualTo(order.id());
        assertThat(refund.amountPaisa()).isEqualTo(payment.amountPaisa()).isEqualTo(8000);
        assertThat(refund.method()).isEqualTo(PaymentMethod.FONEPAY);
        assertThat(refund.reason()).isEqualTo("item returned");
        assertThat(refund.cashSessionId()).isEqualTo(payment.cashSessionId());

        assertThat(orders.order(order.id()).paymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
        // The original payment row is unchanged: the ledger is append-only.
        assertThat(payments.payments(order.id())).singleElement().isEqualTo(payment);
        assertThat(payments.refunds(order.id())).singleElement().isEqualTo(refund);
        assertThat(payments.activePayment(order.id())).isEmpty();
        assertThat(count("SELECT COUNT(*) FROM audit_logs"
                + " WHERE entity_type = 'REFUND' AND action = 'RECORD'")).isOne();
    }

    @Test
    void refundNeedsAReasonAnOpenSessionAndAPaidOrder() {
        Order order = create(momo, 1);

        assertThat(reasonOf(() -> payments.refund(order.id(), "   ")))
                .isEqualTo(PaymentException.Reason.REASON_REQUIRED);
        assertThat(reasonOf(() -> payments.refund(order.id(), "wrong")))
                .isEqualTo(PaymentException.Reason.NOT_PAID);

        payments.pay(order.id(), PaymentMethod.CASH, null);
        CashSession session = cash.currentSession().orElseThrow();
        cash.close(session.id(), 10000, "");

        assertThat(reasonOf(() -> payments.refund(order.id(), "wrong")))
                .isEqualTo(PaymentException.Reason.SESSION_REQUIRED);
        assertThat(count("SELECT COUNT(*) FROM refunds")).isZero();
    }

    @Test
    void refundThenPayAgainKeepsEveryRow() {
        Order order = create(momo, 1);
        Payment first = payments.pay(order.id(), PaymentMethod.FONEPAY, "TXN-1");
        payments.refund(order.id(), "wrong method");

        Payment second = payments.pay(order.id(), PaymentMethod.CASH, null);

        assertThat(second.id()).isNotEqualTo(first.id());
        assertThat(second.method()).isEqualTo(PaymentMethod.CASH);
        assertThat(orders.order(order.id()).paymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(payments.payments(order.id())).containsExactly(first, second);
        assertThat(payments.refunds(order.id())).singleElement()
                .satisfies(refund -> assertThat(refund.paymentId()).isEqualTo(first.id()));
        assertThat(payments.activePayment(order.id())).contains(second);
    }

    @Test
    void aSecondRefundTargetsTheNewPayment() {
        Order order = create(momo, 1);
        Payment first = payments.pay(order.id(), PaymentMethod.CASH, null);
        Refund firstRefund = payments.refund(order.id(), "first problem");
        Payment second = payments.pay(order.id(), PaymentMethod.FONEPAY, "TXN-2");

        Refund secondRefund = payments.refund(order.id(), "second problem");

        assertThat(firstRefund.paymentId()).isEqualTo(first.id());
        assertThat(secondRefund.paymentId()).isEqualTo(second.id());
        assertThat(secondRefund.method()).isEqualTo(PaymentMethod.FONEPAY);
        assertThat(payments.payments(order.id())).containsExactly(first, second);
        assertThat(payments.refunds(order.id())).containsExactly(firstRefund, secondRefund);
        assertThat(orders.order(order.id()).paymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void aCancelledRefundedOrderCannotBePaidAgain() {
        Order order = create(momo, 1);
        payments.pay(order.id(), PaymentMethod.CASH, null);
        orders.changeStatus(order.id(), OrderStatus.PENDING, OrderStatus.CANCELLED,
                "customer left", false);
        payments.refund(order.id(), "customer left");

        assertThat(reasonOf(() -> payments.pay(order.id(), PaymentMethod.CASH, null)))
                .isEqualTo(PaymentException.Reason.ORDER_CANCELLED);
        assertThat(count("SELECT COUNT(*) FROM payments")).isOne();
        assertThat(orders.order(order.id()).paymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void parallelPaymentsCreateOneRow() throws Exception {
        Order order = create(momo, 1);

        List<String> outcomes = runTogether(6, () -> {
            try {
                payments.pay(order.id(), PaymentMethod.CASH, null);
                return "PAID";
            } catch (PaymentException rejected) {
                return rejected.reason().name();
            }
        });

        assertThat(outcomes).filteredOn("PAID"::equals).hasSize(1);
        assertThat(outcomes).allSatisfy(outcome ->
                assertThat(outcome).isIn("PAID", "ALREADY_PAID", "STATUS_CONFLICT"));
        assertThat(count("SELECT COUNT(*) FROM payments")).isOne();
        assertThat(orders.order(order.id()).paymentStatus()).isEqualTo(PaymentStatus.PAID);
    }

    @Test
    void parallelRefundsCreateOneRefundRow() throws Exception {
        Order order = create(momo, 1);
        payments.pay(order.id(), PaymentMethod.CASH, null);

        List<String> outcomes = runTogether(6, () -> {
            try {
                payments.refund(order.id(), "duplicate attempt");
                return "REFUNDED";
            } catch (PaymentException rejected) {
                return rejected.reason().name();
            }
        });

        assertThat(outcomes).filteredOn("REFUNDED"::equals).hasSize(1);
        assertThat(outcomes).allSatisfy(outcome ->
                assertThat(outcome).isIn("REFUNDED", "NOT_PAID", "STATUS_CONFLICT",
                        "ACTIVE_PAYMENT_MISSING"));
        assertThat(count("SELECT COUNT(*) FROM refunds")).isOne();
        assertThat(orders.order(order.id()).paymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void cashExpectationUsesTheRefundsOwnSessionAndExcludesDigitalMoney() {
        Order cashOrder = create(momo, 1);
        payments.pay(cashOrder.id(), PaymentMethod.CASH, null);
        CashSession first = cash.currentSession().orElseThrow();
        cash.close(first.id(), 18000, "");

        CashSession second = cash.open(5000);
        Refund refund = payments.refund(cashOrder.id(), "returned after close");
        assertThat(refund.cashSessionId()).isEqualTo(second.id());

        Order digital = create(tea, 1);
        payments.pay(digital.id(), PaymentMethod.FONEPAY, "TXN-9");

        ClosePreview preview = cash.previewClose(second.id());
        assertThat(preview.expectedCashPaisa()).isEqualTo(5000 - 8000);
    }

    private Order create(String menuItemId, int quantity) {
        return orders.createOrder(new OrderCommand(
                List.of(new OrderLineRequest(menuItemId, quantity)), null));
    }

    private static List<String> runTogether(int threads, java.util.concurrent.Callable<String> work)
            throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<String>> results = new ArrayList<>();
            for (int index = 0; index < threads; index++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return work.call();
                }));
            }
            start.countDown();
            List<String> outcomes = new ArrayList<>();
            for (Future<String> result : results) {
                outcomes.add(result.get(30, TimeUnit.SECONDS));
            }
            return outcomes;
        } finally {
            pool.shutdownNow();
        }
    }

    private int count(String sql) {
        Integer value = jdbc.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }

    private static PaymentException.Reason reasonOf(ThrowableAssert.ThrowingCallable call) {
        try {
            call.call();
            return null;
        } catch (PaymentException expected) {
            return expected.reason();
        } catch (Throwable unexpected) {
            throw new AssertionError(unexpected);
        }
    }

    private static Path tempDirectory() {
        try {
            return Files.createDirectories(
                    Path.of("target", "payments-test", UUID.randomUUID().toString()));
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
