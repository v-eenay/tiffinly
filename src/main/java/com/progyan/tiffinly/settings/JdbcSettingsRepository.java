package com.progyan.tiffinly.settings;

import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * SQL for the branch/key/value settings table. Package-private: the rest of the
 * application reads settings through {@link SettingsService}.
 */
@Repository
class JdbcSettingsRepository {

    private final JdbcTemplate jdbc;

    JdbcSettingsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Map<String, String> values(String branchId) {
        Map<String, String> values = new HashMap<>();
        jdbc.query("SELECT key, value FROM settings WHERE branch_id = ?",
                resultSet -> {
                    values.put(resultSet.getString("key"), resultSet.getString("value"));
                },
                branchId);
        return values;
    }

    void upsert(String branchId, String key, String value, String now) {
        jdbc.update("INSERT INTO settings (branch_id, key, value, updated_at)"
                        + " VALUES (?, ?, ?, ?)"
                        + " ON CONFLICT(branch_id, key)"
                        + " DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at",
                branchId, key, value, now);
    }
}
