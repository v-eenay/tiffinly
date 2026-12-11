package com.progyan.tiffinly.backup;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Snapshot file names, retention and the offline restore step.
 *
 * <p>Names follow {@code tiffinly-<kind>-yyyyMMdd-HHmmss.db}; a second snapshot in the
 * same second gets a {@code -2}, {@code -3} suffix, so no backup overwrites another.
 * The kind in the name is how automatic, manual and safety files stay apart. The
 * restore step runs before the database opens and never pairs an old WAL file with a
 * different database.
 */
public final class BackupFiles {

    /** Written next to the database: the file to install on the next start. */
    public static final String MARKER = "restore.pending";
    /** Staged copy of the chosen backup. */
    public static final String PENDING = "restore-pending.db";

    static final String AUTO = "auto";
    static final String MANUAL = "manual";
    static final String SAFETY = "safety";
    static final String BEFORE_RESTORE = "before-restore";

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final String PREFIX = "tiffinly-";
    private static final Pattern NAME =
            Pattern.compile("^tiffinly-[a-z-]+-\\d{8}-\\d{6}(-\\d+)?\\.db$");

    private BackupFiles() {
    }

    /** A free path in {@code dir}; the caller creates the file. */
    public static Path unique(Path dir, String kind, Clock clock) {
        String base = PREFIX + kind + "-" + LocalDateTime.now(clock).format(STAMP);
        Path candidate = dir.resolve(base + ".db");
        for (int suffix = 2; Files.exists(candidate); suffix++) {
            candidate = dir.resolve(base + "-" + suffix + ".db");
        }
        return candidate;
    }

    /** Snapshots of one kind, newest first. Only files this app named are returned. */
    public static List<Path> list(Path dir, String kind) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        String prefix = PREFIX + kind + "-";
        try (Stream<Path> files = Files.list(dir)) {
            return files
                    .filter(Files::isRegularFile)
                    .filter(file -> NAME.matcher(file.getFileName().toString()).matches())
                    .filter(file -> file.getFileName().toString().startsWith(prefix))
                    .sorted(Comparator.comparing((Path file) -> file.getFileName().toString())
                            .reversed())
                    .toList();
        } catch (IOException failure) {
            return List.of();
        }
    }

    /**
     * Deletes the oldest snapshots of one kind beyond {@code keep}. Unrelated files
     * and other kinds are never touched.
     *
     * @return how many files were deleted
     */
    public static int prune(Path dir, String kind, int keep) {
        List<Path> files = list(dir, kind);
        int deleted = 0;
        for (int index = Math.max(0, keep); index < files.size(); index++) {
            try {
                Files.deleteIfExists(files.get(index));
                deleted++;
            } catch (IOException ignored) {
                // A locked old backup is not worth failing the new one over.
            }
        }
        return deleted;
    }

    /**
     * Copies a checked backup to {@link #PENDING} and writes the marker, so the next
     * start installs it. The copy lands under a spare name first, so an interrupted
     * copy can never leave a marker pointing at half a database.
     *
     * @return the staged file
     */
    public static Path stage(Path dataDir, Path candidate) {
        Path chosen = candidate.toAbsolutePath().normalize();
        Path pending = dataDir.resolve(PENDING);
        Path part = dataDir.resolve(PENDING + ".part");
        if (!Files.isRegularFile(chosen) || chosen.equals(pending)) {
            throw new BackupException(BackupException.Reason.CANDIDATE_INVALID,
                    "Choose a database backup file.");
        }
        try {
            Files.copy(chosen, part, StandardCopyOption.REPLACE_EXISTING);
            Files.move(part, pending, StandardCopyOption.REPLACE_EXISTING);
            Files.writeString(dataDir.resolve(MARKER),
                    PENDING + System.lineSeparator());
            return pending;
        } catch (IOException failure) {
            try {
                Files.deleteIfExists(part);
            } catch (IOException ignored) {
                // The spare file is ignored by every reader.
            }
            throw new BackupException(BackupException.Reason.RESTORE_FAILED,
                    "Could not stage the restore: " + failure.getMessage(), failure);
        }
    }

    /**
     * Installs the staged restore, if a marker asks for it. Runs before the pool opens.
     * The current database and its WAL sidecars move to one {@code before-restore}
     * name; on any failure the current database is put back and nothing is lost.
     *
     * @return the database path after a restore, or null when no restore was pending
     */
    public static Path applyPendingRestore(Path dataDir, Path databaseFile) {
        Path marker = dataDir.resolve(MARKER);
        if (!Files.isRegularFile(marker)) {
            return null;
        }
        Path pending = null;
        try {
            String name = Files.readString(marker).trim();
            pending = dataDir.resolve(name).normalize();
            if (!dataDir.normalize().equals(pending.getParent())
                    || !Files.isRegularFile(pending)) {
                Files.deleteIfExists(marker);
                throw new BackupException(BackupException.Reason.RESTORE_FAILED,
                        "The staged restore file is missing.");
            }
            Path aside = unique(dataDir, BEFORE_RESTORE, Clock.systemDefaultZone());
            boolean hadCurrent = Files.exists(databaseFile);
            if (hadCurrent) {
                Files.move(databaseFile, aside, StandardCopyOption.REPLACE_EXISTING);
            }
            moveSidecar(databaseFile, aside, "-wal");
            moveSidecar(databaseFile, aside, "-shm");
            try {
                Files.move(pending, databaseFile, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException failure) {
                if (hadCurrent) {
                    Files.move(aside, databaseFile, StandardCopyOption.REPLACE_EXISTING);
                    restoreSidecar(aside, databaseFile, "-wal");
                    restoreSidecar(aside, databaseFile, "-shm");
                }
                throw failure;
            }
            Files.deleteIfExists(marker);
            return databaseFile;
        } catch (IOException failure) {
            throw new BackupException(BackupException.Reason.RESTORE_FAILED,
                    "Could not install the restore: " + failure.getMessage(), failure);
        }
    }

    private static void moveSidecar(Path databaseFile, Path aside, String suffix) throws IOException {
        Path sidecar = Path.of(databaseFile + suffix);
        if (Files.exists(sidecar)) {
            Files.move(sidecar, Path.of(aside + suffix), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void restoreSidecar(Path aside, Path databaseFile, String suffix) {
        Path moved = Path.of(aside + suffix);
        if (Files.exists(moved)) {
            try {
                Files.move(moved, Path.of(databaseFile + suffix),
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // The database itself is back; a lost sidecar is a checkpoint, not data.
            }
        }
    }
}
