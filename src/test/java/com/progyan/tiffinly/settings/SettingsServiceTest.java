package com.progyan.tiffinly.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.progyan.tiffinly.common.AppIdentity;
import com.progyan.tiffinly.common.config.AppSettings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Settings against a real migrated database: documented defaults, a persisted
 * round-trip, rejection without partial writes, and the language key.
 */
@SpringBootTest
class SettingsServiceTest {

    private static final Path DATA_DIR = tempDirectory();

    @DynamicPropertySource
    static void dataDirectory(DynamicPropertyRegistry registry) {
        registry.add("tiffinly.data-dir", DATA_DIR::toString);
    }

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JdbcSettingsRepository repository;

    @Autowired
    AppIdentity identity;

    @Autowired
    AppSettings appSettings;

    @Autowired
    Clock clock;

    @BeforeEach
    void clearSettings() {
        jdbc.update("DELETE FROM settings");
    }

    @Test
    void suppliesTheDocumentedDefaultsWhenNothingIsStored() {
        SettingsServiceImpl service = fresh();
        SettingsSnapshot current = service.current();

        assertThat(current.businessName()).isEqualTo("Tiffinly Canteen");
        assertThat(current.businessDayCutoff()).isEqualTo(LocalTime.MIDNIGHT);
        assertThat(current.receiptMode()).isEqualTo(ReceiptMode.DETAILED);
        assertThat(current.receiptFooter()).isEmpty();
        assertThat(current.defaultPaymentMode()).isEqualTo(PaymentMode.CASH);
        assertThat(current.printAuto()).isTrue();
        assertThat(current.announceAuto()).isTrue();
        assertThat(current.displayMaxTokens()).isEqualTo(12);
        assertThat(current.displayScreenIndex()).isEqualTo(1);
        assertThat(current.backupDir()).endsWith("backups");
        assertThat(current.backupKeep()).isEqualTo(30);
        assertThat(service.language()).isEqualTo("en");
    }

    @Test
    void savesAndReloadsEveryValue() {
        SettingsSnapshot saved = fresh().save(new SettingsSnapshot(
                "  Canteen Two  ",
                LocalTime.of(3, 30),
                ReceiptMode.TOKEN_ONLY,
                "  Thank you  ",
                PaymentMode.FONEPAY,
                false,
                false,
                8,
                2,
                "D:/backups/tiffinly",
                14));

        assertThat(saved.businessName()).isEqualTo("Canteen Two");
        assertThat(saved.receiptFooter()).isEqualTo("Thank you");
        assertThat(saved.displayScreenIndex()).isEqualTo(2);
        assertThat(fresh().current()).isEqualTo(saved);
        assertThat(count()).isEqualTo(11);
    }

    @Test
    void rejectsInvalidValuesWithoutWritingAnything() {
        SettingsServiceImpl service = fresh();
        SettingsSnapshot good = service.current();

        assertThat(reasonOf(() -> service.save(new SettingsSnapshot(
                "  ", good.businessDayCutoff(), good.receiptMode(), "", good.defaultPaymentMode(),
                true, true, 12, 1, "backups", 30))))
                .isEqualTo(SettingsException.Reason.NAME_REQUIRED);
        assertThat(reasonOf(() -> service.save(new SettingsSnapshot(
                "Canteen", good.businessDayCutoff(), good.receiptMode(), "", good.defaultPaymentMode(),
                true, true, 0, 1, "backups", 30))))
                .isEqualTo(SettingsException.Reason.TOKENS_INVALID);
        assertThat(reasonOf(() -> service.save(new SettingsSnapshot(
                "Canteen", good.businessDayCutoff(), good.receiptMode(), "", good.defaultPaymentMode(),
                true, true, 12, 1, "backups", 0))))
                .isEqualTo(SettingsException.Reason.KEEP_INVALID);

        assertThat(count()).isZero();
    }

    @Test
    void keepsTheScreenIndexInRange() {
        SettingsSnapshot good = fresh().current();

        SettingsSnapshot saved = fresh().save(new SettingsSnapshot(
                "Canteen", good.businessDayCutoff(), good.receiptMode(), "",
                good.defaultPaymentMode(), true, true, 12, 99, "backups", 30));

        assertThat(saved.displayScreenIndex()).isEqualTo(1);
    }

    @Test
    void storesTheLanguageSeparately() {
        SettingsServiceImpl service = fresh();

        service.saveLanguage("ne");

        assertThat(fresh().language()).isEqualTo("ne");
        assertThat(reasonOf(() -> service.saveLanguage("fr")))
                .isEqualTo(SettingsException.Reason.LANGUAGE_UNSUPPORTED);
        assertThat(fresh().language()).isEqualTo("ne");
    }

    private SettingsServiceImpl fresh() {
        return new SettingsServiceImpl(repository, identity, appSettings, clock);
    }

    private int count() {
        Integer rows = jdbc.queryForObject("SELECT COUNT(*) FROM settings", Integer.class);
        return rows == null ? 0 : rows;
    }

    private static SettingsException.Reason reasonOf(Runnable action) {
        try {
            action.run();
            return null;
        } catch (SettingsException expected) {
            return expected.reason();
        }
    }

    private static Path tempDirectory() {
        try {
            return Files.createDirectories(Path.of("target", "settings-test", UUID.randomUUID().toString()));
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
