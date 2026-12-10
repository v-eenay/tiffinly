package com.progyan.tiffinly.hardware.printer;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** SQL for {@code print_jobs}. Package-private: only the print service writes jobs. */
@Repository
class JdbcPrintJobRepository {

    private static final String COLUMNS =
            "id, order_id, kind, status, attempts, last_error, created_at, updated_at";

    private static final RowMapper<PrintJob> JOB = (resultSet, rowNumber) -> new PrintJob(
            resultSet.getString("id"),
            resultSet.getString("order_id"),
            PrintKind.valueOf(resultSet.getString("kind")),
            PrintJobStatus.valueOf(resultSet.getString("status")),
            resultSet.getInt("attempts"),
            resultSet.getString("last_error"),
            resultSet.getString("created_at"),
            resultSet.getString("updated_at"));

    private final JdbcTemplate jdbc;

    JdbcPrintJobRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    void insert(String id, String orderId, PrintKind kind, String now) {
        jdbc.update("INSERT INTO print_jobs"
                        + " (id, order_id, kind, status, attempts, created_at, updated_at)"
                        + " VALUES (?, ?, ?, 'PENDING', 0, ?, ?)",
                id, orderId, kind.name(), now, now);
    }

    Optional<PrintJob> oldestPending() {
        List<PrintJob> jobs = jdbc.query(
                "SELECT " + COLUMNS + " FROM print_jobs WHERE status = 'PENDING'"
                        + " ORDER BY created_at, rowid LIMIT 1",
                JOB);
        return jobs.stream().findFirst();
    }

    Optional<PrintJob> find(String id) {
        return jdbc.query("SELECT " + COLUMNS + " FROM print_jobs WHERE id = ?", JOB, id)
                .stream().findFirst();
    }

    /** Guarded claim: zero rows means another worker or a recovery took the job. */
    int claim(String id, String now) {
        return jdbc.update("UPDATE print_jobs SET status = 'PRINTING',"
                        + " attempts = attempts + 1, updated_at = ?"
                        + " WHERE id = ? AND status = 'PENDING'",
                now, id);
    }

    int finish(String id, PrintJobStatus status, String error, String now) {
        return jdbc.update("UPDATE print_jobs SET status = ?, last_error = ?, updated_at = ?"
                        + " WHERE id = ? AND status = 'PRINTING'",
                status.name(), error, now, id);
    }

    int retry(String id, String now) {
        return jdbc.update("UPDATE print_jobs SET status = 'PENDING', updated_at = ?"
                + " WHERE id = ? AND status = 'PRINTING'", now, id);
    }

    /** Startup recovery: a job left in flight belongs to a dead process, so run it again. */
    int requeueInterrupted(String now) {
        return jdbc.update("UPDATE print_jobs SET status = 'PENDING', updated_at = ?"
                + " WHERE status = 'PRINTING'", now);
    }

    /**
     * Orders with a failed send and no later successful send. Counted per order, so a
     * failed receipt and a failed reprint of the same order count once.
     */
    int failedOrders() {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(DISTINCT f.order_id) FROM print_jobs f WHERE f.status = 'FAILED'"
                        + " AND NOT EXISTS (SELECT 1 FROM print_jobs d"
                        + "  WHERE d.order_id = f.order_id AND d.status = 'DONE'"
                        + "  AND d.updated_at >= f.updated_at)", Integer.class);
        return count == null ? 0 : count;
    }

    /** The latest failed send's stored reason, if any. */
    String lastFailureReason() {
        List<String> reasons = jdbc.query(
                "SELECT last_error FROM print_jobs WHERE status = 'FAILED'"
                        + " AND last_error IS NOT NULL ORDER BY updated_at DESC, rowid DESC LIMIT 1",
                (resultSet, rowNumber) -> resultSet.getString("last_error"));
        return reasons.stream().findFirst().orElse(null);
    }

    int countByStatus(PrintJobStatus status) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM print_jobs WHERE status = ?", Integer.class, status.name());
        return count == null ? 0 : count;
    }
}
