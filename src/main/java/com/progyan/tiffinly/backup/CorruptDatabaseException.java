package com.progyan.tiffinly.backup;

import java.nio.file.Path;

/**
 * The live database failed its full integrity check. Startup stops before Spring and
 * Flyway open the file, so nothing writes to a damaged database.
 */
public class CorruptDatabaseException extends RuntimeException {

    private final Path databaseFile;
    private final String detail;

    public CorruptDatabaseException(Path databaseFile, String detail) {
        super("The database at " + databaseFile + " is damaged: " + detail);
        this.databaseFile = databaseFile;
        this.detail = detail;
    }

    public CorruptDatabaseException(Path databaseFile, String detail, Throwable cause) {
        super("The database at " + databaseFile + " is damaged: " + detail, cause);
        this.databaseFile = databaseFile;
        this.detail = detail;
    }

    public Path databaseFile() {
        return databaseFile;
    }

    /** The lines SQLite printed, or the error text. */
    public String detail() {
        return detail;
    }
}
