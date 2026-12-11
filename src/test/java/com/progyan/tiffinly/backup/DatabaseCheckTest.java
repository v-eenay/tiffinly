package com.progyan.tiffinly.backup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.progyan.tiffinly.common.config.SqliteDataSources;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The full startup check: a good file passes, a damaged one blocks, a new one is fine. */
class DatabaseCheckTest {

    @TempDir
    Path tempDir;

    @Test
    void aMigratedDatabasePasses() {
        Path database = migratedDatabase(tempDir.resolve("tiffinly.db"));

        assertThatCode(() -> DatabaseCheck.requireHealthy(database)).doesNotThrowAnyException();
    }

    @Test
    void aMissingFileIsAFirstStart() {
        Path database = tempDir.resolve("tiffinly.db");

        assertThatCode(() -> DatabaseCheck.requireHealthy(database)).doesNotThrowAnyException();
        assertThat(database).doesNotExist();
    }

    @Test
    void bytesThatAreNotADatabaseAreReportedAsDamaged() throws Exception {
        Path database = tempDir.resolve("tiffinly.db");
        Files.write(database, new byte[4096]);

        assertThatThrownBy(() -> DatabaseCheck.requireHealthy(database))
                .isInstanceOf(CorruptDatabaseException.class)
                .hasMessageContaining("damaged");
    }

    @Test
    void aTruncatedDatabaseIsReportedAsDamaged() throws Exception {
        Path database = migratedDatabase(tempDir.resolve("tiffinly.db"));
        byte[] bytes = Files.readAllBytes(database);
        Files.write(database, java.util.Arrays.copyOf(bytes, bytes.length / 3));

        assertThatThrownBy(() -> DatabaseCheck.requireHealthy(database))
                .isInstanceOf(CorruptDatabaseException.class);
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
