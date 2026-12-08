package com.progyan.tiffinly.common.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Builds the single SQLite data source used by the application.
 *
 * <p>Every physical connection must receive the pragmas from the specification.
 * They are passed through the JDBC URL so the driver applies them when it opens a
 * connection, including replacement connections created by the pool. Verify the
 * effective values ({@code PRAGMA foreign_keys}, {@code journal_mode},
 * {@code synchronous}, {@code busy_timeout}) during the startup checks and in
 * database tests; see {@code wiki/database.md}.
 */
public final class SqliteDataSources {

    private static final String PRAGMAS =
            "foreign_keys=on&journal_mode=WAL&synchronous=NORMAL&busy_timeout=5000";

    private SqliteDataSources() {
    }

    public static HikariDataSource create(Path databaseFile, int poolSize) {
        Path parent = databaseFile.toAbsolutePath().getParent();
        try {
            if (parent != null) {
                Files.createDirectories(parent);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create data directory " + parent, e);
        }

        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:sqlite:" + databaseFile.toAbsolutePath().normalize() + "?" + PRAGMAS);
        config.setPoolName("tiffinly-sqlite");
        config.setMaximumPoolSize(poolSize);
        config.setMinimumIdle(1);
        return new HikariDataSource(config);
    }
}
