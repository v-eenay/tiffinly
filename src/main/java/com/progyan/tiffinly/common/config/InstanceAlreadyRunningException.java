package com.progyan.tiffinly.common.config;

import java.nio.file.Path;

/**
 * Another Tiffinly process holds the data directory lock. A second copy must not
 * open the same database, spool or devices, so it stops before Spring boots.
 */
public class InstanceAlreadyRunningException extends RuntimeException {

    private final Path lockFile;

    public InstanceAlreadyRunningException(Path lockFile) {
        super("Another Tiffinly copy is already open on " + lockFile);
        this.lockFile = lockFile;
    }

    public Path lockFile() {
        return lockFile;
    }
}
