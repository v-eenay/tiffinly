package com.progyan.tiffinly.common.config;

import com.progyan.tiffinly.backup.BackupFiles;
import com.zaxxer.hikari.HikariDataSource;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * Persistence wiring: one SQLite pool and append-only Flyway migrations applied at
 * startup. Schema details and migration policy are documented in
 * {@code wiki/database.md}.
 */
@Configuration(proxyBeanMethods = false)
@EnableTransactionManagement
public class DatabaseConfig {

    @Bean(destroyMethod = "close")
    HikariDataSource dataSource(AppSettings settings) {
        // A staged restore replaces the file before the first connection opens.
        BackupFiles.applyPendingRestore(settings.resolvedDataDir(), settings.databaseFile());
        return SqliteDataSources.create(settings.databaseFile(), settings.poolSize());
    }

    @Bean(initMethod = "migrate")
    Flyway flyway(DataSource dataSource) {
        return Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .cleanDisabled(true)
                .load();
    }

    @Bean
    JdbcTemplate jdbcTemplate(DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }

    /** Short SQLite write transactions; services mark their write methods. */
    @Bean
    DataSourceTransactionManager transactionManager(DataSource dataSource) {
        return new DataSourceTransactionManager(dataSource);
    }
}
