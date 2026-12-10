package com.progyan.tiffinly.backup;

import com.progyan.tiffinly.common.config.AppSettings;
import com.progyan.tiffinly.settings.SettingsService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * SQLite snapshots with {@code VACUUM INTO}, retention limited to automatic files,
 * and a restore that is staged here and installed on the next start.
 *
 * <p>No method runs inside a database transaction: {@code VACUUM} needs its own
 * autocommit connection, and a restore only copies files.
 */
@Service
public class BackupServiceImpl implements BackupService {

    private static final Logger LOG = LoggerFactory.getLogger(BackupServiceImpl.class);

    private final DataSource dataSource;
    private final SettingsService settings;
    private final AppSettings appSettings;
    private final Clock clock;

    BackupServiceImpl(DataSource dataSource, SettingsService settings, AppSettings appSettings,
                      Clock clock) {
        this.dataSource = dataSource;
        this.settings = settings;
        this.appSettings = appSettings;
        this.clock = clock;
    }

    @Override
    public Path backupNow() {
        return snapshot(settings.current().backupDir(), BackupFiles.MANUAL);
    }

    @Override
    public Path automaticBackup() {
        String dir = settings.current().backupDir();
        Path file = snapshot(dir, BackupFiles.AUTO);
        BackupFiles.prune(Path.of(dir), BackupFiles.AUTO, settings.current().backupKeep());
        return file;
    }

    @Override
    public List<Path> backups() {
        Path dir = Path.of(settings.current().backupDir());
        List<Path> all = new ArrayList<>();
        all.addAll(BackupFiles.list(dir, BackupFiles.AUTO));
        all.addAll(BackupFiles.list(dir, BackupFiles.MANUAL));
        all.addAll(BackupFiles.list(dir, BackupFiles.SAFETY));
        all.sort(Comparator.comparing((Path file) -> file.getFileName().toString()).reversed());
        return all;
    }

    @Override
    public RestoreStage stageRestore(Path candidate) {
        Path chosen = candidate == null ? null : candidate.toAbsolutePath().normalize();
        Path database = appSettings.databaseFile().toAbsolutePath().normalize();
        if (chosen == null || chosen.equals(database) || !Files.isRegularFile(chosen)) {
            throw new BackupException(BackupException.Reason.CANDIDATE_INVALID,
                    "Choose a database backup file.");
        }
        validate(chosen, database);

        Path dataDir = appSettings.resolvedDataDir();
        Path safety = BackupFiles.unique(dataDir, BackupFiles.SAFETY, clock);
        vacuumInto(safety);
        Path pending = dataDir.resolve(BackupFiles.PENDING);
        Path part = dataDir.resolve(BackupFiles.PENDING + ".part");
        try {
            // The copy lands under a spare name first: an interrupted copy can never
            // leave a marker pointing at half a database.
            Files.copy(chosen, part, StandardCopyOption.REPLACE_EXISTING);
            Files.move(part, pending, StandardCopyOption.REPLACE_EXISTING);
            Files.writeString(dataDir.resolve(BackupFiles.MARKER),
                    BackupFiles.PENDING + System.lineSeparator());
        } catch (IOException failure) {
            try {
                Files.deleteIfExists(part);
            } catch (IOException ignored) {
                // The spare file is ignored by every reader.
            }
            throw new BackupException(BackupException.Reason.RESTORE_FAILED,
                    "Could not stage the restore: " + failure.getMessage(), failure);
        }
        return new RestoreStage(safety, pending);
    }

    /** The candidate must pass SQLite's full check and must not be from a newer schema. */
    private void validate(Path candidate, Path database) {
        int candidateVersion = schemaVersion(candidate);
        if (candidateVersion < 0) {
            throw new BackupException(BackupException.Reason.CANDIDATE_INVALID,
                    "The file is not a readable Tiffinly database.");
        }
        int currentVersion = schemaVersion(database);
        if (candidateVersion > currentVersion) {
            throw new BackupException(BackupException.Reason.CANDIDATE_TOO_NEW,
                    "The backup comes from a newer version of the app.");
        }
    }

    /**
     * @return the Flyway version in the file, or -1 when it is not our database
     */
    private static int schemaVersion(Path file) {
        String url = "jdbc:sqlite:" + file.toString();
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            try (ResultSet check = statement.executeQuery("PRAGMA integrity_check")) {
                if (!check.next() || !"ok".equalsIgnoreCase(check.getString(1))) {
                    return -1;
                }
            }
            try (ResultSet tables = statement.executeQuery(
                    "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table'"
                            + " AND name IN ('orders', 'settings', 'flyway_schema_history')")) {
                if (!tables.next() || tables.getInt(1) < 3) {
                    return -1;
                }
            }
            try (ResultSet version = statement.executeQuery(
                    "SELECT COALESCE(MAX(CAST(version AS INTEGER)), 0) FROM flyway_schema_history")) {
                return version.next() ? version.getInt(1) : 0;
            }
        } catch (SQLException unreadable) {
            return -1;
        }
    }

    private Path snapshot(String dirName, String kind) {
        Path dir = Path.of(dirName);
        try {
            Files.createDirectories(dir);
            if (!Files.isWritable(dir)) {
                throw new BackupException(BackupException.Reason.DIR_UNAVAILABLE,
                        "The backup folder is not writable.");
            }
        } catch (IOException failure) {
            throw new BackupException(BackupException.Reason.DIR_UNAVAILABLE,
                    "The backup folder cannot be created: " + failure.getMessage(), failure);
        }
        Path file = BackupFiles.unique(dir, kind, clock);
        try {
            vacuumInto(file);
        } catch (RuntimeException failure) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
                // An incomplete file is harmless; it is never listed as a success.
            }
            throw failure;
        }
        LOG.info("Wrote backup {}", file);
        return file;
    }

    /** One consistent snapshot on a dedicated autocommit connection. */
    private void vacuumInto(Path target) {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(true);
            try (PreparedStatement statement = connection.prepareStatement("VACUUM INTO ?")) {
                statement.setString(1, target.toString());
                statement.execute();
            }
        } catch (SQLException failure) {
            throw new BackupException(BackupException.Reason.WRITE_FAILED,
                    "Could not write the backup: " + failure.getMessage(), failure);
        }
    }
}
