package com.progyan.tiffinly.orders;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * SQL for orders, their item snapshots and status history. Package-private: other
 * modules reach orders through {@link OrderService}. Every statement is branch-scoped
 * and binds values.
 */
@Repository
class JdbcOrderRepository {

    private static final String COLUMNS =
            "id, business_date, token_no, order_no, status, payment_status, total_paisa,"
                    + " note, cash_session_id, created_at, updated_at, ready_at, completed_at,"
                    + " cancel_reason";

    private static final RowMapper<Order> ORDER = (resultSet, rowNumber) -> new Order(
            resultSet.getString("id"),
            LocalDate.parse(resultSet.getString("business_date")),
            resultSet.getInt("token_no"),
            resultSet.getString("order_no"),
            OrderStatus.valueOf(resultSet.getString("status")),
            PaymentStatus.valueOf(resultSet.getString("payment_status")),
            resultSet.getLong("total_paisa"),
            resultSet.getString("note"),
            resultSet.getString("cash_session_id"),
            resultSet.getString("created_at"),
            resultSet.getString("updated_at"),
            resultSet.getString("ready_at"),
            resultSet.getString("completed_at"),
            resultSet.getString("cancel_reason"),
            List.of());

    private static final RowMapper<OrderLine> LINE = (resultSet, rowNumber) -> new OrderLine(
            resultSet.getString("id"),
            resultSet.getString("menu_item_id"),
            resultSet.getString("item_name"),
            resultSet.getLong("unit_price_paisa"),
            resultSet.getInt("quantity"),
            resultSet.getLong("line_total_paisa"));

    private static final RowMapper<OrderStatusHistory> HISTORY = (resultSet, rowNumber) -> {
        String from = resultSet.getString("from_status");
        return new OrderStatusHistory(
                resultSet.getString("id"),
                resultSet.getString("order_id"),
                from == null ? null : OrderStatus.valueOf(from),
                OrderStatus.valueOf(resultSet.getString("to_status")),
                resultSet.getString("reason"),
                resultSet.getString("changed_by"),
                resultSet.getString("changed_at"));
    };

    private final JdbcTemplate jdbc;

    JdbcOrderRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    void insertOrder(String id, String branchId, LocalDate businessDate, int tokenNo,
                     String orderNo, OrderStatus status, PaymentStatus paymentStatus,
                     long totalPaisa, String note, String cashSessionId, String actorId,
                     String now) {
        jdbc.update("INSERT INTO orders"
                        + " (id, branch_id, business_date, token_no, order_no, status,"
                        + " payment_status, total_paisa, note, cash_session_id, created_by,"
                        + " created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, branchId, businessDate.toString(), tokenNo, orderNo, status.name(),
                paymentStatus.name(), totalPaisa, note, cashSessionId, actorId, now, now);
    }

    void insertLine(String id, String orderId, String menuItemId, String itemName,
                    long unitPricePaisa, int quantity, long lineTotalPaisa) {
        jdbc.update("INSERT INTO order_items"
                        + " (id, order_id, menu_item_id, item_name, unit_price_paisa, quantity,"
                        + " line_total_paisa) VALUES (?, ?, ?, ?, ?, ?, ?)",
                id, orderId, menuItemId, itemName, unitPricePaisa, quantity, lineTotalPaisa);
    }

    void insertHistory(String id, String orderId, OrderStatus fromStatus, OrderStatus toStatus,
                       String reason, String actorId, String now) {
        jdbc.update("INSERT INTO order_status_history"
                        + " (id, order_id, from_status, to_status, reason, changed_by, changed_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                id, orderId, fromStatus == null ? null : fromStatus.name(), toStatus.name(),
                reason, actorId, now);
    }

    Optional<Order> find(String orderId, String branchId) {
        return jdbc.query(
                        "SELECT " + COLUMNS + " FROM orders WHERE id = ? AND branch_id = ?",
                        ORDER, orderId, branchId)
                .stream().findFirst();
    }

    List<OrderLine> lines(String orderId) {
        return jdbc.query(
                "SELECT id, menu_item_id, item_name, unit_price_paisa, quantity, line_total_paisa"
                        + " FROM order_items WHERE order_id = ? ORDER BY rowid",
                LINE, orderId);
    }

    List<Order> active(String branchId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM orders WHERE branch_id = ?"
                        + " AND status IN ('PENDING', 'PREPARING', 'READY')"
                        + " ORDER BY created_at DESC, token_no DESC",
                ORDER, branchId);
    }

    /** Guarded cache update: zero rows means the status moved or the order is gone. */
    int markPaid(String orderId, String branchId, PaymentStatus expected, String now) {
        return jdbc.update("UPDATE orders SET payment_status = 'PAID', updated_at = ?"
                        + " WHERE id = ? AND branch_id = ? AND payment_status = ?",
                now, orderId, branchId, expected.name());
    }

    List<OrderStatusHistory> history(String orderId) {
        return jdbc.query(
                "SELECT id, order_id, from_status, to_status, reason, changed_by, changed_at"
                        + " FROM order_status_history WHERE order_id = ?"
                        + " ORDER BY changed_at, rowid",
                HISTORY, orderId);
    }

    /** Guarded update: zero rows means the state changed or the order is gone. */
    int updateStatus(String orderId, String branchId, OrderStatus expectedStatus,
                     OrderStatus nextStatus, String now, String reason) {
        String next = nextStatus.name();
        return jdbc.update("UPDATE orders SET status = ?, updated_at = ?,"
                        + " ready_at = CASE WHEN ? = 'READY' AND ready_at IS NULL THEN ? ELSE ready_at END,"
                        + " completed_at = CASE WHEN ? = 'COMPLETED' THEN ? ELSE completed_at END,"
                        + " cancel_reason = CASE WHEN ? = 'CANCELLED' THEN ? ELSE cancel_reason END"
                        + " WHERE id = ? AND branch_id = ? AND status = ?",
                next, now, next, now, next, now, next, reason,
                orderId, branchId, expectedStatus.name());
    }
}
