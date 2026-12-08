package com.progyan.tiffinly.common.config;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Device-local configuration that must be known before the database is opened.
 * Business settings (cutoff, receipt mode, devices) are stored per branch in the
 * {@code settings} table, not here.
 *
 * @param dataDir writable directory for the database, backups and logs; empty means
 *                the OS user-data directory
 * @param dbFile database file name inside {@code dataDir}
 * @param poolSize Hikari connection pool size; SQLite needs a small pool
 */
@ConfigurationProperties("tiffinly")
public record AppSettings(String dataDir, String dbFile, int poolSize) {

    public AppSettings {
        if (dbFile == null || dbFile.isBlank()) {
            dbFile = "tiffinly.db";
        }
        if (poolSize <= 0) {
            poolSize = 5;
        }
    }

    public Path resolvedDataDir() {
        return AppDirectories.resolveDataDir(dataDir);
    }

    public Path databaseFile() {
        return resolvedDataDir().resolve(dbFile);
    }
}
