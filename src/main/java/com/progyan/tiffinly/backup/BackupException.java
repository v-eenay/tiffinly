package com.progyan.tiffinly.backup;

/** A backup or restore step failed; the reason is short enough for the status line. */
public class BackupException extends RuntimeException {

    public enum Reason {
        /** The chosen folder does not exist and cannot be created, or is not writable. */
        DIR_UNAVAILABLE,
        /** SQLite could not write the snapshot. */
        WRITE_FAILED,
        /** The chosen file is not a readable database with the expected tables. */
        CANDIDATE_INVALID,
        /** The backup was made by a newer schema than this app understands. */
        CANDIDATE_TOO_NEW,
        /** Staging or applying a restore failed. */
        RESTORE_FAILED
    }

    private final Reason reason;

    public BackupException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public BackupException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
