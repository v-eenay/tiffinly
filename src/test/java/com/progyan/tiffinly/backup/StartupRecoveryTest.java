package com.progyan.tiffinly.backup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.progyan.tiffinly.common.config.SqliteDataSources;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A damaged live database can be replaced from a checked backup under the data dir. */
class StartupRecoveryTest {

    @TempDir
    Path tempDir;

    @Test
    void onlyCheckedBackupsInTheDefaultFolderAreOffered() throws Exception {
        Path backups = StartupRecovery.backupsFolder(tempDir);
        Files.createDirectories(backups);
        Path good = migratedDatabase(backups.resolve("tiffinly-auto-20260101-120000.db"));
        Files.write(backups.resolve("tiffinly-auto-20260102-120000.db"), new byte[2048]);
        Files.copy(good, backups.resolve("not-a-backup.db"));

        List<Path> offered = StartupRecovery.restorableBackups(tempDir);

        assertThat(offered).containsExactly(good);
    }

    @Test
    void noBackupFolderMeansNoChoice() {
        assertThat(StartupRecovery.restorableBackups(tempDir)).isEmpty();
    }

    @Test
    void aDamagedFileIsNotOffered() throws Exception {
        Path backups = StartupRecovery.backupsFolder(tempDir);
        Files.createDirectories(backups);
        Path bad = backups.resolve("tiffinly-auto-20260102-120000.db");
        Files.write(bad, new byte[2048]);

        assertThatThrownBy(() -> StartupRecovery.stage(tempDir, bad))
                .isInstanceOf(BackupException.class);
    }

    @Test
    void theChosenBackupReplacesTheDamagedDatabaseAndTheOldFileIsKept() throws Exception {
        Path backups = StartupRecovery.backupsFolder(tempDir);
        Files.createDirectories(backups);
        Path good = migratedDatabase(backups.resolve("tiffinly-auto-20260101-120000.db"));
        Path live = tempDir.resolve("tiffinly.db");
        byte[] damaged = "this is not a database".getBytes();
        Files.write(live, damaged);

        assertThatThrownBy(() -> DatabaseCheck.requireHealthy(live))
                .isInstanceOf(CorruptDatabaseException.class);

        Path staged = StartupRecovery.stage(tempDir, good);
        assertThat(staged).isEqualTo(tempDir.resolve(BackupFiles.PENDING));
        assertThat(tempDir.resolve(BackupFiles.MARKER)).exists();

        Path installed = BackupFiles.applyPendingRestore(tempDir, live);

        assertThat(installed).isEqualTo(live);
        assertThatCode(() -> DatabaseCheck.requireHealthy(live)).doesNotThrowAnyException();
        assertThat(tempDir.resolve(BackupFiles.MARKER)).doesNotExist();

        Path kept = BackupFiles.list(tempDir, "before-restore").getFirst();
        assertThat(Files.readAllBytes(kept)).isEqualTo(damaged);
    }

    private static Path migratedDatabase(Path file) {
        try (HikariDataSource dataSource = SqliteDataSources.create(file, 2)) {
            Flyway.configure()
                    .dataSource(dataSource)
                    .locations("classpath:db/migration")
                    .load()
                    .migrate();
        }
        return file;
    }
}
