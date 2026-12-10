package com.progyan.tiffinly.backup;

import java.nio.file.Path;
import java.util.List;

/**
 * Local database snapshots and a staged restore.
 *
 * <p>A backup is a consistent SQLite {@code VACUUM INTO} snapshot, never a copy of a
 * live file while its WAL may hold committed rows. Automatic and manual files carry
 * different name prefixes, so retention can prune only automatic ones. A restore is
 * validated and staged under the data directory; the running database is replaced on
 * the next start, before the connection pool opens, and the previous file is kept.
 *
 * <p>Every call may touch a slow disk; call it off the JavaFX thread.
 */
public interface BackupService {

    /** Writes a manual snapshot into the configured backup folder and returns it. */
    Path backupNow();

    /** Writes a startup snapshot and prunes older automatic ones. */
    Path automaticBackup();

    /** Our snapshots in the backup folder, newest first. Other files are never listed. */
    List<Path> backups();

    /**
     * Checks the candidate, saves a safety copy of the current database, and stages
     * the candidate for the next start. The chosen file is never changed.
     */
    RestoreStage stageRestore(Path candidate);

    /** Where the safety copy went and which file will replace the database. */
    record RestoreStage(Path safetyCopy, Path pendingFile) {
    }
}
