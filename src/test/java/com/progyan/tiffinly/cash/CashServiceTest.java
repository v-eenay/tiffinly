package com.progyan.tiffinly.cash;

import static org.assertj.core.api.Assertions.assertThat;

import com.progyan.tiffinly.common.AppIdentity;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Cash sessions against a real migrated database: one open session, the expected-cash
 * formula from the cash ledger, a signed difference, the close warnings and the audit
 * trail.
 */
@SpringBootTest
class CashServiceTest {

    private static final Path DATA_DIR = tempDirectory();
    private static final String NOON = "2026-12-08T12:00:00+05:45";

    @DynamicPropertySource
    static void dataDirectory(DynamicPropertyRegistry registry) {
        registry.add("tiffinly.data-dir", DATA_DIR::toString);
    }

    @Autowired
    CashService cash;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppIdentity identity;

    private int orders;

    @BeforeEach
    void clearCash() {
        jdbc.update("DELETE FROM refunds");
        jdbc.update("DELETE FROM payments");
        jdbc.update("DELETE FROM order_status_history");
        jdbc.update("DELETE FROM order_items");
        jdbc.update("DELETE FROM orders");
        jdbc.update("DELETE FROM cash_sessions");
        jdbc.update("DELETE FROM audit_logs");
        orders = 0;
    }

    @Test
    void opensOneSessionAtATimeWithTheOpeningFloat() {
        CashSession session = cash.open(10000);

        assertThat(session.open()).isTrue();
        assertThat(session.openingFloatPaisa()).isEqualTo(10000);
        assertThat(session.businessDate()).isEqualTo(LocalDate.now(ZoneId.systemDefault()));
        assertThat(cash.currentSession()).contains(session);

        assertThat(reasonOf(() -> cash.open(0))).isEqualTo(CashException.Reason.ALREADY_OPEN);
        assertThat(count("SELECT COUNT(*) FROM cash_sessions")).isOne();
    }

    @Test
    void rejectsNegativeAmountsAndUnknownSessions() {
        assertThat(reasonOf(() -> cash.open(-1))).isEqualTo(CashException.Reason.FLOAT_INVALID);

        CashSession session = cash.open(0);

        assertThat(reasonOf(() -> cash.close(session.id(), -1, ""))).isEqualTo(CashException.Reason.COUNT_INVALID);
        assertThat(reasonOf(() -> cash.previewClose("missing"))).isEqualTo(CashException.Reason.NOT_FOUND);
    }

    @Test
    void closeUsesOnlyThisSessionsCashLedger() {
        CashSession session = cash.open(10000);
        insertPayment(insertOrder(session.id(), 20000, "PAID"), session.id(), "CASH", 20000);
        insertPayment(insertOrder(session.id(), 5000, "PAID"), session.id(), "FONEPAY", 5000);
        insertCashRefund(insertOrder(session.id(), 3000, "REFUNDED"), session.id(), 3000);

        ClosePreview preview = cash.previewClose(session.id());

        assertThat(preview.expectedCashPaisa()).isEqualTo(27000);
        assertThat(preview.businessDateRolledOver()).isFalse();

        CashSession closed = cash.close(session.id(), 27000, "  drawer count  ");

        assertThat(closed.open()).isFalse();
        assertThat(closed.expectedCashPaisa()).isEqualTo(27000);
        assertThat(closed.countedCashPaisa()).isEqualTo(27000);
        assertThat(closed.differencePaisa()).isZero();
        assertThat(closed.note()).isEqualTo("drawer count");
        assertThat(cash.currentSession()).isEmpty();
        assertThat(reasonOf(() -> cash.close(session.id(), 1, "")))
                .isEqualTo(CashException.Reason.ALREADY_CLOSED);
    }

    @Test
    void keepsASignedExpectedCashAndDifference() {
        CashSession session = cash.open(100);
        insertCashRefund(insertOrder(session.id(), 3000, "REFUNDED"), session.id(), 3000);

        CashSession closed = cash.close(session.id(), 0, "");

        assertThat(closed.expectedCashPaisa()).as("refunds of earlier sessions can outweigh the float").isEqualTo(-2900);
        assertThat(closed.countedCashPaisa()).isZero();
        assertThat(closed.differencePaisa()).isEqualTo(2900);
    }

    @Test
    void warnsAboutUnfinishedOrdersAndAuditsOpenAndClose() {
        CashSession session = cash.open(5000);
        insertOrder(session.id(), 8000, "UNPAID");

        assertThat(cash.previewClose(session.id()).activeOrderCount()).isOne();

        cash.close(session.id(), 5000, "");

        assertThat(count("SELECT COUNT(*) FROM audit_logs WHERE entity_type = 'CASH_SESSION'"))
                .isEqualTo(2);
    }

    private int count(String sql) {
        Integer count = jdbc.queryForObject(sql, Integer.class);
        return count == null ? 0 : count;
    }

    private String insertOrder(String sessionId, long totalPaisa, String paymentStatus) {
        orders++;
        String id = "order-" + UUID.randomUUID();
        jdbc.update("INSERT INTO orders (id, branch_id, business_date, token_no, order_no, status,"
                        + " payment_status, total_paisa, cash_session_id, created_by, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, 'PENDING', ?, ?, ?, ?, ?, ?)",
                id, identity.branchId(), LocalDate.now().toString(), orders, "ORD-TEST-" + orders,
                paymentStatus, totalPaisa, sessionId, identity.actorId(), NOON, NOON);
        return id;
    }

    private void insertPayment(String orderId, String sessionId, String method, long amountPaisa) {
        insertPayment("pay-" + UUID.randomUUID(), orderId, sessionId, method, amountPaisa);
    }

    private void insertPayment(String paymentId, String orderId, String sessionId, String method,
                               long amountPaisa) {
        jdbc.update("INSERT INTO payments (id, order_id, cash_session_id, method, amount_paisa,"
                        + " created_by, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                paymentId, orderId, sessionId, method, amountPaisa, identity.actorId(), NOON);
    }

    /** A cash refund whose original payment was digital, so cash-in stays untouched. */
    private void insertCashRefund(String orderId, String sessionId, long amountPaisa) {
        String paymentId = "pay-" + UUID.randomUUID();
        insertPayment(paymentId, orderId, sessionId, "FONEPAY", amountPaisa);
        jdbc.update("INSERT INTO refunds (id, payment_id, order_id, cash_session_id, method,"
                        + " amount_paisa, reason, created_by, created_at)"
                        + " VALUES (?, ?, ?, ?, 'CASH', ?, 'test refund', ?, ?)",
                "refund-" + UUID.randomUUID(), paymentId, orderId, sessionId, amountPaisa,
                identity.actorId(), NOON);
    }

    private static CashException.Reason reasonOf(ThrowableAssert.ThrowingCallable call) {
        try {
            call.call();
            return null;
        } catch (CashException expected) {
            return expected.reason();
        } catch (Throwable unexpected) {
            throw new AssertionError(unexpected);
        }
    }

    private static Path tempDirectory() {
        try {
            return Files.createDirectories(Path.of("target", "cash-test", UUID.randomUUID().toString()));
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
