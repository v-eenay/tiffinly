package com.progyan.tiffinly.backup;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Help at startup when the live database fails its integrity check.
 *
 * <p>The damaged database cannot supply its own settings, so the only folder searched
 * is the default {@code <data dir>/backups}. Each file must pass the full check and
 * hold our tables; a damaged or foreign file is never offered. The chosen backup is
 * staged exactly like a restore from Settings, so the next start moves the damaged
 * file and its WAL sidecars to one {@code before-restore} name and installs the copy.
 */
public final class StartupRecovery {

    private StartupRecovery() {
    }

    /** The folder startup searches; the same default the app uses for backups. */
    public static Path backupsFolder(Path dataDir) {
        return dataDir.resolve("backups");
    }

    /** Snapshots this app can restore, newest first; other files are skipped. */
    public static List<Path> restorableBackups(Path dataDir) {
        Path folder = backupsFolder(dataDir);
        List<Path> candidates = new ArrayList<>();
        candidates.addAll(BackupFiles.list(folder, BackupFiles.AUTO));
        candidates.addAll(BackupFiles.list(folder, BackupFiles.MANUAL));
        candidates.addAll(BackupFiles.list(folder, BackupFiles.SAFETY));
        candidates.sort(Comparator.comparing((Path file) -> file.getFileName().toString())
                .reversed());
        return candidates.stream().filter(BackupFileCheck::isRestorable).toList();
    }

    /**
     * Copies the chosen backup into place and writes the restore marker. The next
     * start installs it; the damaged file is kept under a {@code before-restore} name.
     *
     * @return the staged file
     * @throws BackupException when the file cannot be restored or copied
     */
    public static Path stage(Path dataDir, Path candidate) {
        if (!BackupFileCheck.isRestorable(candidate)) {
            throw new BackupException(BackupException.Reason.CANDIDATE_INVALID,
                    "The file is not a readable Tiffinly database.");
        }
        return BackupFiles.stage(dataDir, candidate);
    }
}
