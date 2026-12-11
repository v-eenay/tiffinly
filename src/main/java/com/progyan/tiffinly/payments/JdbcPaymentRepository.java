package com.progyan.tiffinly.payments;

import com.progyan.tiffinly.orders.PaymentStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * SQL for the payment and refund ledger and the cached order payment status.
 * Package-private: other modules reach the ledger through {@link PaymentService}.
 * Ledger reads join the order so they stay branch-scoped.
 */
@Repository
class JdbcPaymentRepository {

    private static final RowMapper<Payment> PAYMENT = (resultSet, rowNumber) -> new Payment(
            resultSet.getString("id"),
            resultSet.getString("order_id"),
            resultSet.getString("cash_session_id"),
            PaymentMethod.valueOf(resultSet.getString("method")),
            resultSet.getLong("amount_paisa"),
            resultSet.getString("reference"),
            resultSet.getString("created_by"),
            resultSet.getString("created_at"));

    private static final RowMapper<Refund> REFUND = (resultSet, rowNumber) -> new Refund(
            resultSet.getString("id"),
            resultSet.getString("payment_id"),
            resultSet.getString("order_id"),
            resultSet.getString("cash_session_id"),
            PaymentMethod.valueOf(resultSet.getString("method")),
            resultSet.getLong("amount_paisa"),
            resultSet.getString("reason"),
            resultSet.getString("created_by"),
            resultSet.getString("created_at"));

    private static final String PAYMENT_COLUMNS =
            "p.id, p.order_id, p.cash_session_id, p.method, p.amount_paisa, p.reference,"
                    + " p.created_by, p.created_at";

    private final JdbcTemplate jdbc;

    JdbcPaymentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    void insertPayment(String id, String orderId, String cashSessionId, PaymentMethod method,
                       long amountPaisa, String reference, String actorId, String now) {
        jdbc.update("INSERT INTO payments"
                        + " (id, order_id, cash_session_id, method, amount_paisa, reference,"
                        + " created_by, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                id, orderId, cashSessionId, method.name(), amountPaisa, reference, actorId, now);
    }

    void insertRefund(String id, String paymentId, String orderId, String cashSessionId,
                      PaymentMethod method, long amountPaisa, String reason, String actorId,
                      String now) {
        jdbc.update("INSERT INTO refunds"
                        + " (id, payment_id, order_id, cash_session_id, method, amount_paisa,"
                        + " reason, created_by, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, paymentId, orderId, cashSessionId, method.name(), amountPaisa, reason,
                actorId, now);
    }

    Optional<Payment> payment(String paymentId, String branchId) {
        return jdbc.query("SELECT " + PAYMENT_COLUMNS + " FROM payments p"
                                + " JOIN orders o ON o.id = p.order_id"
                                + " WHERE p.id = ? AND o.branch_id = ?",
                        PAYMENT, paymentId, branchId)
                .stream().findFirst();
    }

    List<Payment> payments(String orderId, String branchId) {
        return jdbc.query("SELECT " + PAYMENT_COLUMNS + " FROM payments p"
                        + " JOIN orders o ON o.id = p.order_id"
                        + " WHERE p.order_id = ? AND o.branch_id = ?"
                        + " ORDER BY p.created_at, p.rowid",
                PAYMENT, orderId, branchId);
    }

    /** The latest payment with no refund row: the only payment a refund may target. */
    Optional<Payment> activePayment(String orderId, String branchId) {
        return jdbc.query("SELECT " + PAYMENT_COLUMNS + " FROM payments p"
                                + " JOIN orders o ON o.id = p.order_id"
                                + " WHERE p.order_id = ? AND o.branch_id = ?"
                                + " AND NOT EXISTS (SELECT 1 FROM refunds r WHERE r.payment_id = p.id)"
                                + " ORDER BY p.created_at DESC, p.rowid DESC LIMIT 1",
                        PAYMENT, orderId, branchId)
                .stream().findFirst();
    }

    Optional<Refund> refund(String refundId, String branchId) {
        return jdbc.query("SELECT r.id, r.payment_id, r.order_id, r.cash_session_id, r.method,"
                                + " r.amount_paisa, r.reason, r.created_by, r.created_at"
                                + " FROM refunds r JOIN orders o ON o.id = r.order_id"
                                + " WHERE r.id = ? AND o.branch_id = ?",
                        REFUND, refundId, branchId)
                .stream().findFirst();
    }

    List<Refund> refunds(String orderId, String branchId) {
        return jdbc.query("SELECT r.id, r.payment_id, r.order_id, r.cash_session_id, r.method,"
                        + " r.amount_paisa, r.reason, r.created_by, r.created_at"
                        + " FROM refunds r JOIN orders o ON o.id = r.order_id"
                        + " WHERE r.order_id = ? AND o.branch_id = ?"
                        + " ORDER BY r.created_at, r.rowid",
                REFUND, orderId, branchId);
    }

    /**
     * Guarded cache update, written first in the payment transaction. Zero rows means
     * another transaction moved the status first, the order is cancelled, or it is gone.
     */
    int markPaid(String orderId, String branchId, String now) {
        return jdbc.update("UPDATE orders SET payment_status = 'PAID', updated_at = ?"
                        + " WHERE id = ? AND branch_id = ?"
                        + " AND payment_status <> 'PAID' AND status <> 'CANCELLED'",
                now, orderId, branchId);
    }

    /**
     * A refund is allowed only while the order is still {@code PAID}; this is the first
     * statement of the refund transaction.
     */
    int markRefunded(String orderId, String branchId, String now) {
        return jdbc.update("UPDATE orders SET payment_status = 'REFUNDED', updated_at = ?"
                        + " WHERE id = ? AND branch_id = ? AND payment_status = 'PAID'",
                now, orderId, branchId);
    }
}
