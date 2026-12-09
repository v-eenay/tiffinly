package com.progyan.tiffinly.orders;

import static org.assertj.core.api.Assertions.assertThat;

import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.cash.CashSession;
import com.progyan.tiffinly.common.AppIdentity;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.payments.PaymentMethod;
import com.progyan.tiffinly.payments.PaymentService;
import com.progyan.tiffinly.tokens.TokenService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Order creation and the status machine against a real migrated database: token
 * allocation and rollback, snapshots, the zero-total rule, the open-session rule,
 * guarded transitions, history and audit.
 */
@SpringBootTest
class OrderServiceTest {

    private static final Path DATA_DIR = tempDirectory();

    @DynamicPropertySource
    static void dataDirectory(DynamicPropertyRegistry registry) {
        registry.add("tiffinly.data-dir", DATA_DIR::toString);
    }

    @Autowired
    OrderService orders;

    @Autowired
    CashService cash;

    @Autowired
    MenuService menu;

    @Autowired
    TokenService tokens;

    @Autowired
    PaymentService payments;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppIdentity identity;

    @Autowired
    PlatformTransactionManager transactionManager;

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
    void createsOrderWithTokenSnapshotsAndInitialHistory() {
        Order order = orders.createOrder(new OrderCommand(
                List.of(new OrderLineRequest(momo, 2), new OrderLineRequest(tea, 1)),
                "  no onions  "));

        String date = order.businessDate().format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
        assertThat(order.tokenNo()).isOne();
        assertThat(order.orderNo()).isEqualTo("ORD-" + date + "-00001");
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING);
        assertThat(order.paymentStatus()).isEqualTo(PaymentStatus.UNPAID);
        assertThat(order.totalPaisa()).isEqualTo(19000);
        assertThat(order.note()).isEqualTo("no onions");
        assertThat(order.cashSessionId()).isEqualTo(cash.currentSession().orElseThrow().id());
        assertThat(order.lines())
                .extracting(OrderLine::itemName, OrderLine::unitPricePaisa, OrderLine::quantity,
                        OrderLine::lineTotalPaisa)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Momo", 8000L, 2, 16000L),
                        org.assertj.core.groups.Tuple.tuple("Tea", 3000L, 1, 3000L));

        assertThat(orders.history(order.id()))
                .singleElement()
                .satisfies(history -> {
                    assertThat(history.fromStatus()).isNull();
                    assertThat(history.toStatus()).isEqualTo(OrderStatus.PENDING);
                    assertThat(history.changedBy()).isEqualTo(identity.actorId());
                });
    }

    @Test
    void recordsTheChosenPaymentInsideTheOrdersTransaction() {
        Order order = orders.createOrder(new OrderCommand(
                List.of(new OrderLineRequest(momo, 1)), null, PaymentMethod.CASH, "   "));

        assertThat(order.paymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(payments.payments(order.id()))
                .singleElement()
                .satisfies(payment -> {
                    assertThat(payment.amountPaisa()).isEqualTo(order.totalPaisa()).isEqualTo(8000);
                    assertThat(payment.method()).isEqualTo(PaymentMethod.CASH);
                    assertThat(payment.reference()).isNull();
                    assertThat(payment.cashSessionId()).isEqualTo(order.cashSessionId());
                });
        assertThat(count("SELECT COUNT(*) FROM audit_logs"
                + " WHERE entity_type = 'PAYMENT' AND action = 'RECORD'")).isOne();
    }

    @Test
    void snapshotsSurviveMenuEditsAndTheNextOrderUsesTheNewPrice() {
        Order first = create(momo, 1);

        menu.updateItem(momo, "Fried Momo", 9500);

        Order reread = orders.order(first.id());
        assertThat(reread.lines()).singleElement().satisfies(line -> {
            assertThat(line.itemName()).isEqualTo("Momo");
            assertThat(line.unitPricePaisa()).isEqualTo(8000);
            assertThat(line.lineTotalPaisa()).isEqualTo(8000);
        });

        Order second = create(momo, 1);
        assertThat(second.tokenNo()).isEqualTo(2);
        assertThat(second.lines()).singleElement().satisfies(line -> {
            assertThat(line.itemName()).isEqualTo("Fried Momo");
            assertThat(line.unitPricePaisa()).isEqualTo(9500);
        });
    }

    @Test
    void rejectsEmptyBadAndUnavailableItems() {
        assertThat(reasonOf(() -> orders.createOrder(new OrderCommand(List.of(), null))))
                .isEqualTo(OrderException.Reason.EMPTY_ORDER);
        assertThat(reasonOf(() -> create(momo, 0)))
                .isEqualTo(OrderException.Reason.QUANTITY_INVALID);
        assertThat(reasonOf(() -> create("missing", 1)))
                .isEqualTo(OrderException.Reason.ITEM_NOT_FOUND);

        menu.setItemAvailable(momo, false);
        assertThat(reasonOf(() -> create(momo, 1)))
                .isEqualTo(OrderException.Reason.ITEM_UNAVAILABLE);

        menu.setItemAvailable(momo, true);
        menu.archiveItem(tea);
        assertThat(reasonOf(() -> create(tea, 1)))
                .isEqualTo(OrderException.Reason.ITEM_NOT_FOUND);

        menu.setCategoryAvailable(snacks, false);
        assertThat(reasonOf(() -> create(momo, 1)))
                .isEqualTo(OrderException.Reason.ITEM_UNAVAILABLE);

        assertThat(count("SELECT COUNT(*) FROM orders")).isZero();
        assertThat(count("SELECT COALESCE(MAX(last_seq), 0) FROM daily_tokens")).isZero();
    }

    @Test
    void requiresAnOpenSessionAndRejectsAZeroTotal() {
        String water = menu.createItem(snacks, "Water", 0);
        CashSession session = cash.currentSession().orElseThrow();
        cash.close(session.id(), 10000, "");

        assertThat(reasonOf(() -> create(momo, 1)))
                .isEqualTo(OrderException.Reason.SESSION_REQUIRED);

        cash.open(0);
        assertThat(reasonOf(() -> create(water, 1)))
                .isEqualTo(OrderException.Reason.ZERO_TOTAL);
        assertThat(count("SELECT COUNT(*) FROM orders")).isZero();
        assertThat(count("SELECT COALESCE(MAX(last_seq), 0) FROM daily_tokens")).isZero();
    }

    @Test
    void parallelCreatesGiveUniqueConsecutiveTokens() throws Exception {
        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        try {
            for (int index = 0; index < threads; index++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return create(momo, 1).tokenNo();
                }));
            }
            start.countDown();
            List<Integer> tokens = new ArrayList<>();
            for (Future<Integer> result : results) {
                tokens.add(result.get(30, TimeUnit.SECONDS));
            }

            assertThat(tokens).containsExactlyInAnyOrder(1, 2, 3, 4, 5, 6);
            assertThat(count("SELECT COUNT(DISTINCT token_no) FROM orders")).isEqualTo(threads);
            assertThat(count("SELECT COUNT(*) FROM orders")).isEqualTo(threads);
            assertThat(count("SELECT last_seq FROM daily_tokens")).isEqualTo(threads);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void aRolledBackTransactionReleasesTheAllocatedToken() {
        CashSession session = cash.currentSession().orElseThrow();
        new TransactionTemplate(transactionManager).execute(status -> {
            tokens.nextToken(identity.branchId(), session.businessDate());
            status.setRollbackOnly();
            return null;
        });

        Order order = create(momo, 1);

        assertThat(order.tokenNo()).isOne();
        assertThat(count("SELECT last_seq FROM daily_tokens")).isOne();
    }

    @Test
    void continuesFromTheStoredSequence() {
        CashSession session = cash.currentSession().orElseThrow();
        create(momo, 1);
        jdbc.update("UPDATE daily_tokens SET last_seq = 40"
                        + " WHERE branch_id = ? AND business_date = ?",
                identity.branchId(), session.businessDate().toString());

        Order next = create(tea, 1);

        assertThat(next.tokenNo()).isEqualTo(41);
        assertThat(next.orderNo()).endsWith("-00041");
    }

    @Test
    void followsThePermittedStatusPathAndRecordsHistory() {
        Order order = create(momo, 1);

        Order preparing = move(order, OrderStatus.PREPARING, null);
        assertThat(preparing.status()).isEqualTo(OrderStatus.PREPARING);

        Order ready = move(preparing, OrderStatus.READY, null);
        assertThat(ready.readyAt()).isNotNull();

        Order backToPreparing = move(ready, OrderStatus.PREPARING, null);
        Order readyAgain = move(backToPreparing, OrderStatus.READY, null);
        assertThat(readyAgain.readyAt()).as("the first ready time is kept").isEqualTo(ready.readyAt());

        Order completed = move(readyAgain, OrderStatus.COMPLETED, null);
        assertThat(completed.status()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(completed.completedAt()).isNotNull();
        assertThat(orders.history(order.id())).hasSize(6);
    }

    @Test
    void rejectsIllegalStaleAndReasonlessMoves() {
        Order order = create(momo, 1);

        assertThat(reasonOf(() -> orders.changeStatus(order.id(), OrderStatus.PENDING,
                OrderStatus.COMPLETED, null, true)))
                .isEqualTo(OrderException.Reason.ILLEGAL_TRANSITION);
        assertThat(reasonOf(() -> orders.changeStatus(order.id(), OrderStatus.PREPARING,
                OrderStatus.READY, null, false)))
                .isEqualTo(OrderException.Reason.STALE_STATUS);
        assertThat(reasonOf(() -> orders.changeStatus("missing", OrderStatus.PENDING,
                OrderStatus.READY, null, false)))
                .isEqualTo(OrderException.Reason.NOT_FOUND);
        assertThat(orders.order(order.id()).status()).isEqualTo(OrderStatus.PENDING);

        assertThat(reasonOf(() -> orders.changeStatus(order.id(), OrderStatus.PENDING,
                OrderStatus.CANCELLED, "   ", false)))
                .isEqualTo(OrderException.Reason.REASON_REQUIRED);

        Order cancelled = orders.changeStatus(order.id(), OrderStatus.PENDING,
                OrderStatus.CANCELLED, "  customer left  ", false);
        assertThat(cancelled.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(cancelled.cancelReason()).isEqualTo("customer left");
        assertThat(count("SELECT COUNT(*) FROM audit_logs"
                + " WHERE entity_type = 'ORDER' AND action = 'CANCEL'")).isOne();

        assertThat(reasonOf(() -> orders.changeStatus(cancelled.id(), OrderStatus.CANCELLED,
                OrderStatus.READY, null, false)))
                .isEqualTo(OrderException.Reason.ILLEGAL_TRANSITION);
    }

    @Test
    void completingAnUnpaidOrderNeedsConfirmationAndIsAudited() {
        Order order = create(momo, 1);
        Order ready = move(order, OrderStatus.READY, null);

        assertThat(reasonOf(() -> orders.changeStatus(ready.id(), OrderStatus.READY,
                OrderStatus.COMPLETED, null, false)))
                .isEqualTo(OrderException.Reason.UNPAID_CONFIRM_REQUIRED);
        assertThat(orders.order(order.id()).status()).isEqualTo(OrderStatus.READY);

        Order completed = orders.changeStatus(ready.id(), OrderStatus.READY,
                OrderStatus.COMPLETED, null, true);

        assertThat(completed.status()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(count("SELECT COUNT(*) FROM audit_logs"
                + " WHERE entity_type = 'ORDER' AND action = 'COMPLETE_UNPAID'")).isOne();
    }

    private Order create(String menuItemId, int quantity) {
        return orders.createOrder(new OrderCommand(
                List.of(new OrderLineRequest(menuItemId, quantity)), null));
    }

    private Order move(Order order, OrderStatus next, String reason) {
        return orders.changeStatus(order.id(), order.status(), next, reason, true);
    }

    private int count(String sql) {
        Integer value = jdbc.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }

    private static OrderException.Reason reasonOf(ThrowableAssert.ThrowingCallable call) {
        try {
            call.call();
            return null;
        } catch (OrderException expected) {
            return expected.reason();
        } catch (Throwable unexpected) {
            throw new AssertionError(unexpected);
        }
    }

    private static Path tempDirectory() {
        try {
            return Files.createDirectories(
                    Path.of("target", "orders-test", UUID.randomUUID().toString()));
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
