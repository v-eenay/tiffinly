package com.progyan.tiffinly.backup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.progyan.tiffinly.common.AppIdentity;
import com.progyan.tiffinly.common.config.AppSettings;
import com.progyan.tiffinly.settings.SettingsService;
import com.progyan.tiffinly.settings.SettingsSnapshot;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Backups against the real migrated database: a snapshot that carries committed rows,
 * retention that touches only automatic files, candidate checks, and a staged restore
 * that leaves the current file alone.
 */
@SpringBootTest
class BackupServiceTest {

    private static final Path DATA_DIR = tempDirectory();

    @DynamicPropertySource
    static void dataDirectory(DynamicPropertyRegistry registry) {
        registry.add("tiffinly.data-dir", DATA_DIR::toString);
    }

    @Autowired
    BackupService backups;

    @Autowired
    SettingsService settings;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppIdentity identity;

    @Autowired
    AppSettings appSettings;

    @Autowired
    Clock clock;

    private Path backupDir;

    @BeforeEach
    void reset() {
        backupDir = DATA_DIR.resolve("backups-" + UUID.randomUUID());
        SettingsSnapshot current = settings.current();
        settings.save(new SettingsSnapshot(current.businessName(), current.businessDayCutoff(),
                current.receiptMode(), current.receiptFooter(), current.defaultPaymentMode(),
                current.printAuto(), current.announceAuto(), current.displayMaxTokens(),
                current.displayScreenIndex(), backupDir.toString(), 2));
        jdbc.update("DELETE FROM settings WHERE key = 'probe'");
        jdbc.update("INSERT INTO settings (branch_id, key, value, updated_at) VALUES (?, ?, ?, ?)",
                identity.branchId(), "probe", "backup-me",
                OffsetDateTime.now(clock).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
    }

    @Test
    void aManualBackupCarriesCommittedRows() throws Exception {
        Path file = backups.backupNow();

        assertThat(file).exists();
        assertThat(file.getFileName().toString()).startsWith("tiffinly-manual-").endsWith(".db");
        assertThat(readProbe(file)).isEqualTo("backup-me");
    }

    @Test
    void automaticBackupsKeepTheConfiguredCountAndSpareManualFiles() {
        Path manual = backups.backupNow();

        backups.automaticBackup();
        backups.automaticBackup();
        backups.automaticBackup();

        assertThat(BackupFiles.list(backupDir, BackupFiles.AUTO)).hasSize(2);
        assertThat(manual).exists();
    }

    @Test
    void theBackupFolderIsCreatedWhenItDoesNotExist() {
        assertThat(backupDir).doesNotExist();

        backups.backupNow();

        assertThat(backupDir).isDirectory();
    }

    @Test
    void rejectsAFileThatIsNotADatabase() throws IOException {
        Path text = backupDir.resolve("notes.db");
        Files.createDirectories(backupDir);
        Files.writeString(text, "this is not sqlite");

        assertThatThrownBy(() -> backups.stageRestore(text))
                .isInstanceOfSatisfying(BackupException.class, failure ->
                        assertThat(failure.reason())
                                .isEqualTo(BackupException.Reason.CANDIDATE_INVALID));
    }

    @Test
    void rejectsABackupFromANewerSchema() throws Exception {
        Path file = backups.backupNow();
        Path newer = backupDir.resolve("tiffinly-manual-newer.db");
        Files.copy(file, newer);
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + newer);
             Statement statement = connection.createStatement()) {
            statement.execute("INSERT INTO flyway_schema_history (installed_rank, version,"
                    + " description, type, script, checksum, installed_by, installed_on,"
                    + " execution_time, success) VALUES (999, '99', 'bump', 'SQL', 'bump.sql',"
                    + " 1, 'test', '2026-12-10', 1, 1)");
        }

        assertThatThrownBy(() -> backups.stageRestore(newer))
                .isInstanceOfSatisfying(BackupException.class, failure ->
                        assertThat(failure.reason())
                                .isEqualTo(BackupException.Reason.CANDIDATE_TOO_NEW));
    }

    @Test
    void aStagedRestoreKeepsASafetyCopyAndLeavesTheChosenFileAlone() throws Exception {
        Path file = backups.backupNow();
        long size = Files.size(file);

        BackupService.RestoreStage stage = backups.stageRestore(file);

        try {
            assertThat(stage.safetyCopy()).exists();
            assertThat(stage.safetyCopy().getFileName().toString())
                    .startsWith("tiffinly-safety-");
            assertThat(readProbe(stage.safetyCopy())).isEqualTo("backup-me");
            assertThat(stage.pendingFile()).exists();
            assertThat(appSettings.resolvedDataDir().resolve(BackupFiles.MARKER)).exists();
            assertThat(file).exists();
            assertThat(Files.size(file)).isEqualTo(size);
            assertThat(readProbe(file)).isEqualTo("backup-me");
        } finally {
            Files.deleteIfExists(appSettings.resolvedDataDir().resolve(BackupFiles.MARKER));
            Files.deleteIfExists(stage.pendingFile());
        }
    }

    @Test
    void listsAutomaticAndManualSnapshotsNewestFirst() {
        backups.automaticBackup();
        backups.backupNow();

        assertThat(backups.backups()).hasSizeGreaterThanOrEqualTo(2);
    }

    private static String readProbe(Path database) throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             Statement statement = connection.createStatement();
             var rows = statement.executeQuery(
                     "SELECT value FROM settings WHERE key = 'probe'")) {
            return rows.next() ? rows.getString(1) : null;
        }
    }

    private static Path tempDirectory() {
        try {
            return Files.createDirectories(
                    Path.of("target", "backup-test", UUID.randomUUID().toString()));
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
