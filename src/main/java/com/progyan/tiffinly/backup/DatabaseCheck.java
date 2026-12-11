package com.progyan.tiffinly.backup;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * The full SQLite check of the live database, before Spring or Flyway open it.
 *
 * <p>The specification requires {@code PRAGMA integrity_check}, and a healthy file
 * answers exactly one row {@code ok}. Any other answer, an error or an empty result
 * means the file is not safe to use. A missing file is a first start, not damage.
 * {@code quick_check} and {@code foreign_key_check} are different checks and are not
 * substitutes. The caller runs this off the JavaFX thread.
 */
public final class DatabaseCheck {

    private DatabaseCheck() {
    }

    /**
     * @throws CorruptDatabaseException when the file exists and fails the check
     */
    public static void requireHealthy(Path databaseFile) {
        Path file = databaseFile.toAbsolutePath().normalize();
        if (!Files.exists(file)) {
            return;
        }
        String url = "jdbc:sqlite:" + file;
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            try (ResultSet result = statement.executeQuery("PRAGMA integrity_check")) {
                if (!result.next()) {
                    throw new CorruptDatabaseException(file, "the check returned no result");
                }
                String first = result.getString(1);
                if ("ok".equalsIgnoreCase(first) && !result.next()) {
                    return;
                }
                StringBuilder report = new StringBuilder(first);
                while (result.next()) {
                    report.append("; ").append(result.getString(1));
                }
                throw new CorruptDatabaseException(file, report.toString());
            }
        } catch (SQLException failure) {
            throw new CorruptDatabaseException(file, failure.getMessage(), failure);
        }
    }
}
