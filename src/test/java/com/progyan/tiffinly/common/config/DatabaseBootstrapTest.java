package com.progyan.tiffinly.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Skeleton gate: the migration applies to a fresh file-backed SQLite database, seeds
 * exactly one business/branch/user, and every pooled connection carries the required
 * pragmas.
 */
class DatabaseBootstrapTest {

    @TempDir
    Path tempDir;

    @Test
    void appliesInitialMigrationAndSeedsSingleTenant() throws Exception {
        Path databaseFile = tempDir.resolve("tiffinly.db");

        try (HikariDataSource dataSource = SqliteDataSources.create(databaseFile, 3)) {
            Flyway.configure()
                    .dataSource(dataSource)
                    .locations("classpath:db/migration")
                    .load()
                    .migrate();

            try (Connection connection = dataSource.getConnection();
                 Statement statement = connection.createStatement()) {
                assertThat(query(statement, "SELECT COUNT(*) FROM businesses")).isEqualTo("1");
                assertThat(query(statement, "SELECT COUNT(*) FROM branches")).isEqualTo("1");
                assertThat(query(statement, "SELECT COUNT(*) FROM users")).isEqualTo("1");

                assertThat(query(statement, "PRAGMA foreign_keys")).isEqualTo("1");
                assertThat(query(statement, "PRAGMA journal_mode")).isEqualTo("wal");
                // FULL, not NORMAL: every committed order must survive a power cut.
                assertThat(query(statement, "PRAGMA synchronous")).isEqualTo("2");
                assertThat(query(statement, "PRAGMA busy_timeout")).isEqualTo("5000");
            }
        }
    }

    private static String query(Statement statement, String sql) throws Exception {
        try (ResultSet resultSet = statement.executeQuery(sql)) {
            assertThat(resultSet.next()).isTrue();
            return resultSet.getString(1);
        }
    }
}
