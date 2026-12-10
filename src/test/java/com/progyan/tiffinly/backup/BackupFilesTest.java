package com.progyan.tiffinly.backup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** File names, kind-aware retention and the offline restore step; no Spring or SQLite. */
class BackupFilesTest {

    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-12-10T16:20:00Z"), ZoneId.of("Asia/Kathmandu"));

    @Test
    void namesCarryTheKindAndNeverOverwrite() throws IOException {
        Path dir = Files.createTempDirectory("backup-names");

        Path first = BackupFiles.unique(dir, BackupFiles.MANUAL, CLOCK);
        Files.createFile(first);
        Path second = BackupFiles.unique(dir, BackupFiles.MANUAL, CLOCK);

        assertThat(first.getFileName().toString())
                .isEqualTo("tiffinly-manual-20261210-220500.db");
        assertThat(second.getFileName().toString())
                .isEqualTo("tiffinly-manual-20261210-220500-2.db");
    }

    @Test
    void retainsOnlyTheNewestAutomaticFilesAndLeavesEverythingElse() throws IOException {
        Path dir = Files.createTempDirectory("backup-prune");
        for (int index = 1; index <= 4; index++) {
            Files.writeString(dir.resolve("tiffinly-auto-2026121%d-12000%d.db".formatted(index, index)),
                    "auto");
        }
        Files.writeString(dir.resolve("tiffinly-manual-20261210-120000.db"), "manual");
        Files.writeString(dir.resolve("notes.txt"), "unrelated");
        Files.writeString(dir.resolve("tiffinly-auto-broken.db"), "odd name");

        int deleted = BackupFiles.prune(dir, BackupFiles.AUTO, 2);

        assertThat(deleted).isEqualTo(2);
        assertThat(BackupFiles.list(dir, BackupFiles.AUTO))
                .extracting(file -> file.getFileName().toString())
                .containsExactly(
                        "tiffinly-auto-20261214-120004.db",
                        "tiffinly-auto-20261213-120003.db");
        assertThat(dir.resolve("tiffinly-manual-20261210-120000.db")).exists();
        assertThat(dir.resolve("notes.txt")).exists();
        assertThat(dir.resolve("tiffinly-auto-broken.db")).exists();
    }

    @Test
    void listsOnlyThisAppsFilesNewestFirst() throws IOException {
        Path dir = Files.createTempDirectory("backup-list");
        Files.writeString(dir.resolve("tiffinly-auto-20261210-120000.db"), "a");
        Files.writeString(dir.resolve("tiffinly-auto-20261210-130000.db"), "b");
        Files.writeString(dir.resolve("tiffinly-auto-20261210-140000-2.db"), "c");
        Files.writeString(dir.resolve("other.db"), "x");

        List<Path> files = BackupFiles.list(dir, BackupFiles.AUTO);

        assertThat(files).extracting(file -> file.getFileName().toString())
                .containsExactly(
                        "tiffinly-auto-20261210-140000-2.db",
                        "tiffinly-auto-20261210-130000.db",
                        "tiffinly-auto-20261210-120000.db");
    }

    @Test
    void installsAStagedRestoreAndKeepsTheOldFileWithItsSidecars() throws IOException {
        Path data = Files.createTempDirectory("restore-apply");
        Path database = data.resolve("tiffinly.db");
        Files.writeString(database, "old");
        Files.writeString(Path.of(database + "-wal"), "old-wal");
        Files.writeString(data.resolve(BackupFiles.PENDING), "new");
        Files.writeString(data.resolve(BackupFiles.MARKER), BackupFiles.PENDING);

        Path restored = BackupFiles.applyPendingRestore(data, database);

        assertThat(restored).isEqualTo(database);
        assertThat(Files.readString(database)).isEqualTo("new");
        assertThat(data.resolve(BackupFiles.MARKER)).doesNotExist();
        assertThat(data.resolve(BackupFiles.PENDING)).doesNotExist();
        try (var files = Files.list(data)) {
            List<String> names = files.map(file -> file.getFileName().toString()).toList();
            assertThat(names).anyMatch(name -> name.startsWith("tiffinly-before-restore-"));
            assertThat(names).anyMatch(name -> name.endsWith("-wal"));
        }
    }

    @Test
    void doesNothingWithoutAMarker() {
        Path data = Path.of("target", "backup-files", UUID.randomUUID().toString());
        assertThat(BackupFiles.applyPendingRestore(data, data.resolve("tiffinly.db"))).isNull();
    }

    @Test
    void deletesTheMarkerWhenTheStagedFileIsGone() throws IOException {
        Path data = Files.createTempDirectory("restore-missing");
        Files.writeString(data.resolve(BackupFiles.MARKER), BackupFiles.PENDING);

        assertThatThrownBy(() -> BackupFiles.applyPendingRestore(data, data.resolve("tiffinly.db")))
                .isInstanceOf(BackupException.class)
                .hasMessageContaining("missing");
        assertThat(data.resolve(BackupFiles.MARKER)).doesNotExist();
    }
}
