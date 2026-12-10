package com.progyan.tiffinly.reports;

import static org.assertj.core.api.Assertions.assertThat;

import com.progyan.tiffinly.common.AppIdentity;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Reports against a real migrated database: the worked fixture from
 * {@code wiki/reports.md} with its refund in a later session, no join multiplication,
 * status counts, the cancelled and refunded lists, branch scoping and CSV.
 */
@SpringBootTest
class ReportServiceTest {

    private static final Path DATA_DIR = tempDirectory();

    private static final LocalDate DAY_ONE = LocalDate.of(2026, 12, 8);
    private static final LocalDate DAY_TWO = LocalDate.of(2026, 12, 9);

    @DynamicPropertySource
    static void dataDirectory(DynamicPropertyRegistry registry) {
        registry.add("tiffinly.data-dir", DATA_DIR::toString);
    }

    @Autowired
    ReportService reports;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppIdentity identity;

    @BeforeEach
    void clear() {
        jdbc.update("DELETE FROM refunds");
        jdbc.update("DELETE FROM payments");
        jdbc.update("DELETE FROM print_jobs");
        jdbc.update("DELETE FROM order_status_history");
        jdbc.update("DELETE FROM order_items");
        jdbc.update("DELETE FROM orders");
        jdbc.update("DELETE FROM cash_sessions");
        jdbc.update("DELETE FROM audit_logs");
        jdbc.update("DELETE FROM daily_tokens");
    }

    @Test
    void theWorkedFixtureWithARefundInALaterSession() {
        session("sA", "2026-12-08", 10000);
        session("sB", "2026-12-09", 10000);
        order("o1", "2026-12-08", 1, "COMPLETED", "PAID", 5000, "sA");
        order("o2", "2026-12-08", 2, "COMPLETED", "PAID", 15000, "sA");
        order("o3", "2026-12-08", 3, "COMPLETED", "PAID", 15000, "sA");
        payment("p1", "o1", "sA", "CASH", 5000, "2026-12-08T10:00:00+05:45");
        payment("p2", "o2", "sA", "CASH", 15000, "2026-12-08T11:00:00+05:45");
        payment("p3", "o3", "sA", "KHALTI", 15000, "2026-12-08T12:00:00+05:45");
        refund("r1", "p1", "o1", "sB", "CASH", 5000, "Wrong item",
                "2026-12-09T09:00:00+05:45");
        jdbc.update("UPDATE orders SET payment_status = 'REFUNDED' WHERE id = 'o1'");

        SalesReport first = reports.report(DAY_ONE, DAY_ONE);

        assertThat(first.grossPaisa()).isEqualTo(35000);
        assertThat(first.refundsPaisa()).isZero();
        assertThat(first.netPaisa()).isEqualTo(35000);
        assertThat(method(first, "CASH").grossPaisa()).isEqualTo(20000);
        assertThat(method(first, "CASH").refundsPaisa()).isZero();
        assertThat(method(first, "KHALTI").netPaisa()).isEqualTo(15000);

        SalesReport second = reports.report(DAY_TWO, DAY_TWO);

        assertThat(second.grossPaisa()).isZero();
        assertThat(second.refundsPaisa()).isEqualTo(5000);
        assertThat(second.netPaisa()).isEqualTo(-5000);
        assertThat(second.refundLines())
                .singleElement()
                .satisfies(line -> {
                    assertThat(line.orderNo()).isEqualTo(orderNo(1));
                    assertThat(line.amountPaisa()).isEqualTo(5000);
                    assertThat(line.reason()).isEqualTo("Wrong item");
                });
        assertThat(method(second, "CASH").refundsPaisa()).isEqualTo(5000);

        SalesReport both = reports.report(DAY_ONE, DAY_TWO);

        assertThat(both.grossPaisa()).isEqualTo(35000);
        assertThat(both.refundsPaisa()).isEqualTo(5000);
        assertThat(both.netPaisa()).isEqualTo(30000);
        assertThat(method(both, "CASH").netPaisa()).isEqualTo(15000);
        assertThat(method(both, "KHALTI").netPaisa()).isEqualTo(15000);
        assertThat(method(both, "FONEPAY").netPaisa()).isZero();
    }

    @Test
    void itemTotalsAreNotMultipliedBySeveralPayments() {
        session("sA", "2026-12-08", 0);
        order("o1", "2026-12-08", 1, "COMPLETED", "PAID", 19000, "sA");
        line("l1", "o1", "Momo", 8000, 2, 16000);
        line("l2", "o1", "Tea", 3000, 1, 3000);
        payment("p1", "o1", "sA", "CASH", 19000, "2026-12-08T10:00:00+05:45");
        payment("p2", "o1", "sA", "CASH", 19000, "2026-12-08T10:05:00+05:45");

        SalesReport report = reports.report(DAY_ONE, DAY_ONE);

        assertThat(report.grossPaisa()).isEqualTo(38000);
        assertThat(report.items())
                .extracting(SalesReport.ItemTotal::name, SalesReport.ItemTotal::quantity,
                        SalesReport.ItemTotal::totalPaisa)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Momo", 2L, 16000L),
                        org.assertj.core.groups.Tuple.tuple("Tea", 1L, 3000L));
        assertThat(report.itemCount()).isEqualTo(3);
    }

    @Test
    void countsOrdersByStatusAndListsCancelledOnes() {
        session("sA", "2026-12-08", 0);
        order("o1", "2026-12-08", 1, "PENDING", "UNPAID", 5000, "sA");
        order("o2", "2026-12-08", 2, "PREPARING", "PAID", 8000, "sA");
        order("o3", "2026-12-08", 3, "READY", "PAID", 9000, "sA");
        order("o4", "2026-12-08", 4, "COMPLETED", "PAID", 7000, "sA");
        order("o5", "2026-12-08", 5, "CANCELLED", "REFUNDED", 3000, "sA");
        order("o6", "2026-12-08", 6, "CANCELLED", "UNPAID", 2000, "sA");
        jdbc.update("UPDATE orders SET cancel_reason = 'Customer left' WHERE id = 'o5'");
        line("l1", "o1", "Lassi", 5000, 1, 5000);
        line("l2", "o5", "Samosa", 3000, 1, 3000);

        SalesReport report = reports.report(DAY_ONE, DAY_ONE);

        assertThat(report.statusCounts())
                .extracting(SalesReport.StatusCount::status, SalesReport.StatusCount::orders)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(
                                com.progyan.tiffinly.orders.OrderStatus.PENDING, 1),
                        org.assertj.core.groups.Tuple.tuple(
                                com.progyan.tiffinly.orders.OrderStatus.PREPARING, 1),
                        org.assertj.core.groups.Tuple.tuple(
                                com.progyan.tiffinly.orders.OrderStatus.READY, 1),
                        org.assertj.core.groups.Tuple.tuple(
                                com.progyan.tiffinly.orders.OrderStatus.COMPLETED, 1),
                        org.assertj.core.groups.Tuple.tuple(
                                com.progyan.tiffinly.orders.OrderStatus.CANCELLED, 2));
        assertThat(report.orderCount()).isEqualTo(6);
        assertThat(report.items()).extracting(SalesReport.ItemTotal::name)
                .containsExactly("Lassi");
        assertThat(report.cancelledOrders())
                .extracting(SalesReport.CancelledOrder::orderNo,
                        SalesReport.CancelledOrder::reason)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(orderNo(5), "Customer left"),
                        org.assertj.core.groups.Tuple.tuple(orderNo(6), null));
    }

    @Test
    void leavesAnotherBranchesRowsOut() {
        String otherBranch = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO branches (id, business_id, name, created_at)"
                        + " VALUES (?, (SELECT id FROM businesses ORDER BY created_at LIMIT 1),"
                        + " 'Other', '2026-01-01T00:00:00+05:45')",
                otherBranch);
        session("sA", "2026-12-08", 0);
        order("o1", "2026-12-08", 1, "COMPLETED", "PAID", 5000, "sA");
        payment("p1", "o1", "sA", "CASH", 5000, "2026-12-08T10:00:00+05:45");
        jdbc.update("INSERT INTO cash_sessions (id, branch_id, business_date, opened_at,"
                        + " opened_by, opening_float_paisa) VALUES ('sOther', ?,"
                        + " '2026-12-08', '2026-12-08T09:00:00+05:45', ?, 0)",
                otherBranch, identity.actorId());
        order("oOther", "2026-12-08", 1, "COMPLETED", "PAID", 9999, "sOther", otherBranch);
        jdbc.update("INSERT INTO payments (id, order_id, cash_session_id, method, amount_paisa,"
                        + " created_by, created_at) VALUES ('pOther', 'oOther', 'sOther', 'CASH',"
                        + " 9999, ?, '2026-12-08T10:00:00+05:45')", identity.actorId());

        try {
            SalesReport report = reports.report(DAY_ONE, DAY_ONE);
            assertThat(report.grossPaisa()).isEqualTo(5000);
            assertThat(report.orderCount()).isOne();
        } finally {
            jdbc.update("DELETE FROM payments WHERE order_id = 'oOther'");
            jdbc.update("DELETE FROM orders WHERE id = 'oOther'");
            jdbc.update("DELETE FROM cash_sessions WHERE id = 'sOther'");
            jdbc.update("DELETE FROM branches WHERE id = ?", otherBranch);
        }
    }

    @Test
    void theSameRangeGivesTheSameFiguresOnASecondRead() {
        session("sA", "2026-12-08", 10000);
        order("o1", "2026-12-08", 1, "COMPLETED", "PAID", 12000, "sA");
        line("l1", "o1", "Veg Momo", 12000, 1, 12000);
        payment("p1", "o1", "sA", "CASH", 12000, "2026-12-08T10:00:00+05:45");

        SalesReport first = reports.report(DAY_ONE, DAY_ONE);
        SalesReport second = reports.report(DAY_ONE, DAY_ONE);

        assertThat(second).isEqualTo(first);
        assertThat(first.grossPaisa()).isEqualTo(12000);
    }

    @Test
    void csvOfAStoredReportKeepsTheSameNumbers() {
        session("sA", "2026-12-08", 10000);
        order("o1", "2026-12-08", 1, "COMPLETED", "PAID", 12000, "sA");
        line("l1", "o1", "Momo, Fried", 12000, 1, 12000);
        payment("p1", "o1", "sA", "CASH", 12000, "2026-12-08T10:00:00+05:45");

        String csv = ReportCsv.write(reports.report(DAY_ONE, DAY_ONE));

        assertThat(csv).contains("gross_paisa,12000");
        assertThat(csv).contains("\"Momo, Fried\",1,12000");
    }

    // --- fixture --------------------------------------------------------------

    private static SalesReport.MethodTotal method(SalesReport report, String name) {
        return report.methods().stream()
                .filter(row -> row.method().name().equals(name))
                .findFirst()
                .orElseThrow();
    }

    private static String orderNo(int token) {
        return "ORD-20261208-%05d".formatted(token);
    }

    /** Closed, so several sessions can exist; a report reads closed rows too. */
    private void session(String id, String businessDate, long openingFloat) {
        jdbc.update("INSERT INTO cash_sessions (id, branch_id, business_date, opened_at,"
                        + " opened_by, opening_float_paisa, closed_at, closed_by)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                id, identity.branchId(), businessDate, businessDate + "T08:00:00+05:45",
                identity.actorId(), openingFloat, businessDate + "T22:00:00+05:45",
                identity.actorId());
    }

    private void order(String id, String businessDate, int token, String status,
                       String paymentStatus, long totalPaisa, String sessionId) {
        order(id, businessDate, token, status, paymentStatus, totalPaisa, sessionId,
                identity.branchId());
    }

    private void order(String id, String businessDate, int token, String status,
                       String paymentStatus, long totalPaisa, String sessionId, String branch) {
        jdbc.update("INSERT INTO orders (id, branch_id, business_date, token_no, order_no,"
                        + " status, payment_status, total_paisa, cash_session_id, created_by,"
                        + " created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, branch, businessDate, token, "ORD-" + businessDate.replace("-", "")
                        + "-%05d".formatted(token), status, paymentStatus, totalPaisa,
                sessionId, identity.actorId(), businessDate + "T09:00:00+05:45",
                businessDate + "T09:00:00+05:45");
    }

    private void line(String id, String orderId, String name, long unitPaisa, int quantity,
                      long lineTotalPaisa) {
        jdbc.update("INSERT INTO order_items (id, order_id, item_name, unit_price_paisa,"
                        + " quantity, line_total_paisa) VALUES (?, ?, ?, ?, ?, ?)",
                id, orderId, name, unitPaisa, quantity, lineTotalPaisa);
    }

    private void payment(String id, String orderId, String sessionId, String method,
                         long amountPaisa, String at) {
        jdbc.update("INSERT INTO payments (id, order_id, cash_session_id, method, amount_paisa,"
                        + " created_by, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                id, orderId, sessionId, method, amountPaisa, identity.actorId(), at);
    }

    private void refund(String id, String paymentId, String orderId, String sessionId,
                        String method, long amountPaisa, String reason, String at) {
        jdbc.update("INSERT INTO refunds (id, payment_id, order_id, cash_session_id, method,"
                        + " amount_paisa, reason, created_by, created_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, paymentId, orderId, sessionId, method, amountPaisa, reason,
                identity.actorId(), at);
    }

    private static Path tempDirectory() {
        try {
            return Files.createDirectories(
                    Path.of("target", "reports-test", UUID.randomUUID().toString()));
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }

}
