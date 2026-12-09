package com.progyan.tiffinly.tokens;

import java.time.LocalDate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The single atomic counter statement. Package-private: orders reach tokens through
 * {@link TokenService}. A returned number is not committed until the transaction
 * commits.
 */
@Repository
class JdbcTokenRepository {

    private final JdbcTemplate jdbc;

    JdbcTokenRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    int next(String branchId, LocalDate businessDate) {
        Integer sequence = jdbc.queryForObject(
                "INSERT INTO daily_tokens (branch_id, business_date, last_seq)"
                        + " VALUES (?, ?, 1)"
                        + " ON CONFLICT (branch_id, business_date)"
                        + " DO UPDATE SET last_seq = last_seq + 1"
                        + " RETURNING last_seq",
                Integer.class, branchId, businessDate.toString());
        if (sequence == null) {
            throw new IllegalStateException("token allocation returned no sequence");
        }
        return sequence;
    }
}
