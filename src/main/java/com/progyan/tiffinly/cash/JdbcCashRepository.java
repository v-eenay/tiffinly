package com.progyan.tiffinly.cash;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * SQL for cash sessions and their cash ledger sums. Package-private: other modules
 * reach sessions through {@link CashService}. Every statement is branch-scoped.
 */
@Repository
class JdbcCashRepository {

    private static final String COLUMNS =
            "id, business_date, opened_at, opened_by, opening_float_paisa,"
                    + " closed_at, closed_by, expected_cash_paisa, counted_cash_paisa,"
                    + " difference_paisa, note";

    private static final RowMapper<CashSession> SESSION = (resultSet, rowNumber) -> new CashSession(
            resultSet.getString("id"),
            LocalDate.parse(resultSet.getString("business_date")),
            resultSet.getString("opened_at"),
            resultSet.getString("opened_by"),
            resultSet.getLong("opening_float_paisa"),
            resultSet.getString("closed_at"),
            resultSet.getString("closed_by"),
            nullableLong(resultSet, "expected_cash_paisa"),
            nullableLong(resultSet, "counted_cash_paisa"),
            nullableLong(resultSet, "difference_paisa"),
            resultSet.getString("note"));

    private final JdbcTemplate jdbc;

    JdbcCashRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Optional<CashSession> openSession(String branchId) {
        return jdbc.query(
                        "SELECT " + COLUMNS + " FROM cash_sessions"
                                + " WHERE branch_id = ? AND closed_at IS NULL",
                        SESSION, branchId)
                .stream().findFirst();
    }

    Optional<CashSession> session(String sessionId, String branchId) {
        return jdbc.query(
                        "SELECT " + COLUMNS + " FROM cash_sessions"
                                + " WHERE id = ? AND branch_id = ?",
                        SESSION, sessionId, branchId)
                .stream().findFirst();
    }

    void insert(String id, String branchId, LocalDate businessDate, String openedAt,
                String openedBy, long openingFloatPaisa) {
        jdbc.update("INSERT INTO cash_sessions"
                        + " (id, branch_id, business_date, opened_at, opened_by, opening_float_paisa)"
                        + " VALUES (?, ?, ?, ?, ?, ?)",
                id, branchId, businessDate.toString(), openedAt, openedBy, openingFloatPaisa);
    }

    /** The display name of a user; the POS header shows the seeded operator. */
    String userName(String userId) {
        return jdbc.queryForObject("SELECT name FROM users WHERE id = ?", String.class, userId);
    }

    /** Cash payments recorded in this session; digital methods are excluded. */
    long cashIn(String sessionId, String branchId) {
        return jdbc.queryForObject(
                "SELECT COALESCE(SUM(p.amount_paisa), 0) FROM payments p"
                        + " JOIN orders o ON o.id = p.order_id"
                        + " WHERE p.cash_session_id = ? AND o.branch_id = ? AND p.method = 'CASH'",
                Long.class, sessionId, branchId);
    }

    /** Cash refunds recorded in this session, whichever session took the payment. */
    long cashRefunded(String sessionId, String branchId) {
        return jdbc.queryForObject(
                "SELECT COALESCE(SUM(r.amount_paisa), 0) FROM refunds r"
                        + " JOIN orders o ON o.id = r.order_id"
                        + " WHERE r.cash_session_id = ? AND o.branch_id = ? AND r.method = 'CASH'",
                Long.class, sessionId, branchId);
    }

    /** Orders not yet completed or cancelled; closing is allowed but warns. */
    int activeOrders(String sessionId, String branchId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM orders"
                        + " WHERE cash_session_id = ? AND branch_id = ?"
                        + " AND status IN ('PENDING', 'PREPARING', 'READY')",
                Integer.class, sessionId, branchId);
    }

    /** @return rows closed; 0 when the session was already closed or is gone */
    int close(String sessionId, String branchId, String closedAt, String closedBy,
              long expectedCashPaisa, long countedCashPaisa, long differencePaisa, String note) {
        return jdbc.update("UPDATE cash_sessions SET closed_at = ?, closed_by = ?,"
                        + " expected_cash_paisa = ?, counted_cash_paisa = ?,"
                        + " difference_paisa = ?, note = ?"
                        + " WHERE id = ? AND branch_id = ? AND closed_at IS NULL",
                closedAt, closedBy, expectedCashPaisa, countedCashPaisa, differencePaisa, note,
                sessionId, branchId);
    }

    private static Long nullableLong(java.sql.ResultSet resultSet, String column)
            throws java.sql.SQLException {
        long value = resultSet.getLong(column);
        return resultSet.wasNull() ? null : value;
    }
}
