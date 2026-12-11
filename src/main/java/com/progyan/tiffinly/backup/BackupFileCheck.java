package com.progyan.tiffinly.backup;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Reads a database file the way a restore needs it: the full SQLite check, our core
 * tables and the Flyway version. A damaged or foreign file reports -1.
 */
public final class BackupFileCheck {

    private BackupFileCheck() {
    }

    /** A file this app can restore. */
    public static boolean isRestorable(Path file) {
        return schemaVersion(file) >= 0;
    }

    /** @return the highest Flyway version in the file, or -1 when it is not our database */
    public static int schemaVersion(Path file) {
        String url = "jdbc:sqlite:" + file.toString();
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            try (ResultSet check = statement.executeQuery("PRAGMA integrity_check")) {
                if (!check.next() || !"ok".equalsIgnoreCase(check.getString(1))) {
                    return -1;
                }
            }
            try (ResultSet tables = statement.executeQuery(
                    "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table'"
                            + " AND name IN ('orders', 'settings', 'flyway_schema_history')")) {
                if (!tables.next() || tables.getInt(1) < 3) {
                    return -1;
                }
            }
            try (ResultSet version = statement.executeQuery(
                    "SELECT COALESCE(MAX(CAST(version AS INTEGER)), 0) FROM flyway_schema_history")) {
                return version.next() ? version.getInt(1) : 0;
            }
        } catch (SQLException unreadable) {
            return -1;
        }
    }
}
