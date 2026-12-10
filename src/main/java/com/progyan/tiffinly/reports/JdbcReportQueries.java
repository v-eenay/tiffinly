package com.progyan.tiffinly.reports;

import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.PaymentStatus;
import com.progyan.tiffinly.payments.PaymentMethod;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * The report SQL. Each measure aggregates its own table before it is combined, so a
 * multi-line order or an order with several payments never multiplies a sum. Every
 * statement is branch-scoped and binds its values; business dates compare as stored
 * {@code YYYY-MM-DD} text.
 */
@Repository
class JdbcReportQueries {

    private static final RowMapper<SalesReport.ItemTotal> ITEM = (resultSet, rowNumber) ->
            new SalesReport.ItemTotal(
                    resultSet.getString("item_name"),
                    resultSet.getLong("quantity"),
                    resultSet.getLong("line_total"));

    private static final RowMapper<SalesReport.CancelledOrder> CANCELLED = (resultSet, rowNumber) ->
            new SalesReport.CancelledOrder(
                    resultSet.getInt("token_no"),
                    resultSet.getString("order_no"),
                    LocalDate.parse(resultSet.getString("business_date")),
                    resultSet.getLong("total_paisa"),
                    PaymentStatus.valueOf(resultSet.getString("payment_status")),
                    resultSet.getString("cancel_reason"));

    private static final RowMapper<SalesReport.RefundLine> REFUND = (resultSet, rowNumber) ->
            new SalesReport.RefundLine(
                    resultSet.getString("order_no"),
                    PaymentMethod.valueOf(resultSet.getString("method")),
                    resultSet.getLong("amount_paisa"),
                    resultSet.getString("reason"));

    private final JdbcTemplate jdbc;

    JdbcReportQueries(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    long gross(String branchId, LocalDate from, LocalDate to) {
        return jdbc.queryForObject(
                "SELECT COALESCE(SUM(p.amount_paisa), 0) FROM payments p"
                        + " JOIN cash_sessions s ON s.id = p.cash_session_id"
                        + " JOIN orders o ON o.id = p.order_id"
                        + " WHERE o.branch_id = ? AND s.business_date >= ? AND s.business_date <= ?",
                Long.class, branchId, from.toString(), to.toString());
    }

    long refunds(String branchId, LocalDate from, LocalDate to) {
        return jdbc.queryForObject(
                "SELECT COALESCE(SUM(r.amount_paisa), 0) FROM refunds r"
                        + " JOIN cash_sessions s ON s.id = r.cash_session_id"
                        + " JOIN orders o ON o.id = r.order_id"
                        + " WHERE o.branch_id = ? AND s.business_date >= ? AND s.business_date <= ?",
                Long.class, branchId, from.toString(), to.toString());
    }

    Map<OrderStatus, Integer> statusCounts(String branchId, LocalDate from, LocalDate to) {
        Map<OrderStatus, Integer> counts = new EnumMap<>(OrderStatus.class);
        for (OrderStatus status : OrderStatus.values()) {
            counts.put(status, 0);
        }
        jdbc.query("SELECT status, COUNT(*) AS orders FROM orders"
                        + " WHERE branch_id = ? AND business_date >= ? AND business_date <= ?"
                        + " GROUP BY status",
                (resultSet, rowNumber) -> Map.entry(
                        OrderStatus.valueOf(resultSet.getString("status")),
                        resultSet.getInt("orders")),
                branchId, from.toString(), to.toString())
                .forEach(entry -> counts.put(entry.getKey(), entry.getValue()));
        return counts;
    }

    Map<PaymentMethod, Integer> paymentCounts(String branchId, LocalDate from, LocalDate to) {
        Map<PaymentMethod, Integer> rows = new EnumMap<>(PaymentMethod.class);
        jdbc.query("SELECT p.method, COUNT(*) AS payments FROM payments p"
                        + " JOIN cash_sessions s ON s.id = p.cash_session_id"
                        + " JOIN orders o ON o.id = p.order_id"
                        + " WHERE o.branch_id = ? AND s.business_date >= ? AND s.business_date <= ?"
                        + " GROUP BY p.method",
                (resultSet, rowNumber) -> Map.entry(
                        PaymentMethod.valueOf(resultSet.getString("method")),
                        resultSet.getInt("payments")),
                branchId, from.toString(), to.toString())
                .forEach(entry -> rows.put(entry.getKey(), entry.getValue()));
        return rows;
    }

    Map<PaymentMethod, Long> grossByMethod(String branchId, LocalDate from, LocalDate to) {
        Map<PaymentMethod, Long> rows = new EnumMap<>(PaymentMethod.class);
        jdbc.query("SELECT p.method, COALESCE(SUM(p.amount_paisa), 0) AS amount FROM payments p"
                        + " JOIN cash_sessions s ON s.id = p.cash_session_id"
                        + " JOIN orders o ON o.id = p.order_id"
                        + " WHERE o.branch_id = ? AND s.business_date >= ? AND s.business_date <= ?"
                        + " GROUP BY p.method",
                (resultSet, rowNumber) -> Map.entry(
                        PaymentMethod.valueOf(resultSet.getString("method")),
                        resultSet.getLong("amount")),
                branchId, from.toString(), to.toString())
                .forEach(entry -> rows.put(entry.getKey(), entry.getValue()));
        return rows;
    }

    Map<PaymentMethod, Long> refundsByMethod(String branchId, LocalDate from, LocalDate to) {
        Map<PaymentMethod, Long> rows = new EnumMap<>(PaymentMethod.class);
        jdbc.query("SELECT r.method, COALESCE(SUM(r.amount_paisa), 0) AS amount FROM refunds r"
                        + " JOIN cash_sessions s ON s.id = r.cash_session_id"
                        + " JOIN orders o ON o.id = r.order_id"
                        + " WHERE o.branch_id = ? AND s.business_date >= ? AND s.business_date <= ?"
                        + " GROUP BY r.method",
                (resultSet, rowNumber) -> Map.entry(
                        PaymentMethod.valueOf(resultSet.getString("method")),
                        resultSet.getLong("amount")),
                branchId, from.toString(), to.toString())
                .forEach(entry -> rows.put(entry.getKey(), entry.getValue()));
        return rows;
    }

    /** Non-cancelled order lines grouped by the saved item name. */
    List<SalesReport.ItemTotal> items(String branchId, LocalDate from, LocalDate to) {
        return jdbc.query(
                "SELECT i.item_name, SUM(i.quantity) AS quantity,"
                        + " SUM(i.line_total_paisa) AS line_total"
                        + " FROM order_items i JOIN orders o ON o.id = i.order_id"
                        + " WHERE o.branch_id = ? AND o.business_date >= ? AND o.business_date <= ?"
                        + " AND o.status <> 'CANCELLED'"
                        + " GROUP BY i.item_name"
                        + " ORDER BY line_total DESC, i.item_name",
                ITEM, branchId, from.toString(), to.toString());
    }

    List<SalesReport.CancelledOrder> cancelled(String branchId, LocalDate from, LocalDate to) {
        return jdbc.query("SELECT token_no, order_no, business_date, total_paisa,"
                        + " payment_status, cancel_reason FROM orders"
                        + " WHERE branch_id = ? AND business_date >= ? AND business_date <= ?"
                        + " AND status = 'CANCELLED' ORDER BY business_date, token_no",
                CANCELLED, branchId, from.toString(), to.toString());
    }

    List<SalesReport.RefundLine> refundLines(String branchId, LocalDate from, LocalDate to) {
        return jdbc.query("SELECT o.order_no, r.method, r.amount_paisa, r.reason FROM refunds r"
                        + " JOIN cash_sessions s ON s.id = r.cash_session_id"
                        + " JOIN orders o ON o.id = r.order_id"
                        + " WHERE o.branch_id = ? AND s.business_date >= ? AND s.business_date <= ?"
                        + " ORDER BY s.business_date, r.created_at, r.id",
                REFUND, branchId, from.toString(), to.toString());
    }

    /** Methods that appear only as a refund still get a row. */
    List<SalesReport.MethodTotal> methodTotals(
            Map<PaymentMethod, Integer> counts,
            Map<PaymentMethod, Long> gross,
            Map<PaymentMethod, Long> refunded) {
        List<SalesReport.MethodTotal> rows = new ArrayList<>();
        for (PaymentMethod method : PaymentMethod.values()) {
            rows.add(new SalesReport.MethodTotal(
                    method,
                    counts.getOrDefault(method, 0),
                    gross.getOrDefault(method, 0L),
                    refunded.getOrDefault(method, 0L)));
        }
        return rows;
    }

    List<SalesReport.StatusCount> statusTotals(Map<OrderStatus, Integer> counts) {
        List<SalesReport.StatusCount> rows = new ArrayList<>();
        for (OrderStatus status : OrderStatus.values()) {
            rows.add(new SalesReport.StatusCount(status, counts.getOrDefault(status, 0)));
        }
        return rows;
    }
}
