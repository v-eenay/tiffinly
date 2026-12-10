package com.progyan.tiffinly.settings;

import com.progyan.tiffinly.common.AppIdentity;
import com.progyan.tiffinly.common.config.AppSettings;
import java.time.Clock;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Settings rules: defaults for missing keys, one short transaction per save, and a
 * cached snapshot so screens never read SQLite on the FX thread.
 *
 * <p>Only values with a specified default are given one. An unreadable stored value
 * falls back to its default rather than failing the whole screen.
 */
@Service
public class SettingsServiceImpl implements SettingsService {

    static final String BUSINESS_NAME = "business_name";
    static final String CUTOFF = "business_day_cutoff";
    static final String RECEIPT_MODE = "receipt_mode";
    static final String RECEIPT_FOOTER = "receipt_footer";
    static final String DEFAULT_PAYMENT = "default_payment_mode";
    static final String PRINT_AUTO = "print_auto";
    static final String ANNOUNCE_AUTO = "announce_auto";
    static final String DISPLAY_MAX_TOKENS = "display_max_tokens";
    static final String DISPLAY_SCREEN_INDEX = "display_screen_index";
    static final String BACKUP_DIR = "backup_dir";
    static final String BACKUP_KEEP = "backup_keep";
    static final String LANGUAGE = "language";
    static final String REDUCE_MOTION = "reduce_motion";

    private static final String DEFAULT_BUSINESS_NAME = "Tiffinly Canteen";
    private static final int DEFAULT_DISPLAY_TOKENS = 12;
    private static final int DEFAULT_DISPLAY_SCREEN = 1;
    private static final int DEFAULT_BACKUP_KEEP = 30;
    private static final String DEFAULT_LANGUAGE = "en";
    private static final List<String> LANGUAGES = List.of("en", "ne");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final JdbcSettingsRepository repository;
    private final AppIdentity identity;
    private final AppSettings appSettings;
    private final Clock clock;

    private volatile SettingsSnapshot current;
    private volatile String language = DEFAULT_LANGUAGE;
    private volatile boolean reduceMotion;

    SettingsServiceImpl(JdbcSettingsRepository repository, AppIdentity identity,
                        AppSettings appSettings, Clock clock) {
        this.repository = repository;
        this.identity = identity;
        this.appSettings = appSettings;
        this.clock = clock;
        load();
    }

    @Override
    public SettingsSnapshot current() {
        return current;
    }

    @Override
    public String language() {
        return language;
    }

    @Override
    public boolean reduceMotion() {
        return reduceMotion;
    }

    @Override
    @Transactional
    public SettingsSnapshot save(SettingsSnapshot next) {
        String name = next.businessName() == null ? "" : next.businessName().trim();
        if (name.isEmpty()) {
            throw new SettingsException(SettingsException.Reason.NAME_REQUIRED);
        }
        if (next.displayMaxTokens() < 1 || next.displayMaxTokens() > 30) {
            throw new SettingsException(SettingsException.Reason.TOKENS_INVALID);
        }
        if (next.backupKeep() < 1 || next.backupKeep() > 365) {
            throw new SettingsException(SettingsException.Reason.KEEP_INVALID);
        }
        String footer = next.receiptFooter() == null ? "" : next.receiptFooter().trim();
        String backupDir = next.backupDir() == null || next.backupDir().isBlank()
                ? defaultBackupDir()
                : next.backupDir().trim();

        int screen = next.displayScreenIndex() < 0 || next.displayScreenIndex() > 8
                ? DEFAULT_DISPLAY_SCREEN
                : next.displayScreenIndex();
        SettingsSnapshot saved = new SettingsSnapshot(
                name,
                next.businessDayCutoff(),
                next.receiptMode(),
                footer,
                next.defaultPaymentMode(),
                next.printAuto(),
                next.announceAuto(),
                next.displayMaxTokens(),
                screen,
                backupDir,
                next.backupKeep());
        write(BUSINESS_NAME, saved.businessName());
        write(CUTOFF, saved.businessDayCutoff().format(TIME));
        write(RECEIPT_MODE, saved.receiptMode().name());
        write(RECEIPT_FOOTER, saved.receiptFooter());
        write(DEFAULT_PAYMENT, saved.defaultPaymentMode().name());
        write(PRINT_AUTO, Boolean.toString(saved.printAuto()));
        write(ANNOUNCE_AUTO, Boolean.toString(saved.announceAuto()));
        write(DISPLAY_MAX_TOKENS, Integer.toString(saved.displayMaxTokens()));
        write(DISPLAY_SCREEN_INDEX, Integer.toString(saved.displayScreenIndex()));
        write(BACKUP_DIR, saved.backupDir());
        write(BACKUP_KEEP, Integer.toString(saved.backupKeep()));
        current = saved;
        return saved;
    }

    @Override
    @Transactional
    public void saveLanguage(String languageCode) {
        String code = languageCode == null ? "" : languageCode.toLowerCase(Locale.ROOT);
        if (!LANGUAGES.contains(code)) {
            throw new SettingsException(SettingsException.Reason.LANGUAGE_UNSUPPORTED);
        }
        write(LANGUAGE, code);
        language = code;
    }

    @Override
    @Transactional
    public void saveReduceMotion(boolean reduced) {
        write(REDUCE_MOTION, Boolean.toString(reduced));
        reduceMotion = reduced;
    }

    private void write(String key, String value) {
        repository.upsert(identity.branchId(), key, value,
                OffsetDateTime.now(clock).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
    }

    private void load() {
        Map<String, String> values = repository.values(identity.branchId());
        String storedLanguage = values.getOrDefault(LANGUAGE, DEFAULT_LANGUAGE);
        language = LANGUAGES.contains(storedLanguage) ? storedLanguage : DEFAULT_LANGUAGE;
        reduceMotion = flag(values.get(REDUCE_MOTION), false);
        current = new SettingsSnapshot(
                text(values, BUSINESS_NAME, DEFAULT_BUSINESS_NAME),
                time(values.get(CUTOFF)),
                receiptMode(values.get(RECEIPT_MODE)),
                text(values, RECEIPT_FOOTER, ""),
                paymentMode(values.get(DEFAULT_PAYMENT)),
                flag(values.get(PRINT_AUTO), true),
                flag(values.get(ANNOUNCE_AUTO), true),
                number(values.get(DISPLAY_MAX_TOKENS), DEFAULT_DISPLAY_TOKENS, 1, 30),
                number(values.get(DISPLAY_SCREEN_INDEX), DEFAULT_DISPLAY_SCREEN, 0, 8),
                text(values, BACKUP_DIR, defaultBackupDir()),
                number(values.get(BACKUP_KEEP), DEFAULT_BACKUP_KEEP, 1, 365));
    }

    private String defaultBackupDir() {
        return appSettings.resolvedDataDir().resolve("backups").toString();
    }

    private static String text(Map<String, String> values, String key, String fallback) {
        String value = values.get(key);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static LocalTime time(String value) {
        try {
            return value == null ? LocalTime.MIDNIGHT : LocalTime.parse(value, TIME);
        } catch (RuntimeException invalid) {
            return LocalTime.MIDNIGHT;
        }
    }

    private static ReceiptMode receiptMode(String value) {
        try {
            return value == null ? ReceiptMode.DETAILED : ReceiptMode.valueOf(value);
        } catch (IllegalArgumentException invalid) {
            return ReceiptMode.DETAILED;
        }
    }

    private static PaymentMode paymentMode(String value) {
        try {
            return value == null ? PaymentMode.CASH : PaymentMode.valueOf(value);
        } catch (IllegalArgumentException invalid) {
            return PaymentMode.CASH;
        }
    }

    private static boolean flag(String value, boolean fallback) {
        return value == null ? fallback : Boolean.parseBoolean(value);
    }

    private static int number(String value, int fallback, int min, int max) {
        try {
            int parsed = value == null ? fallback : Integer.parseInt(value);
            return parsed < min || parsed > max ? fallback : parsed;
        } catch (NumberFormatException invalid) {
            return fallback;
        }
    }

    /** For tests and dependent wiring that need the package-private keys. */
    static List<String> keys() {
        return List.of(BUSINESS_NAME, CUTOFF, RECEIPT_MODE, RECEIPT_FOOTER, DEFAULT_PAYMENT,
                PRINT_AUTO, ANNOUNCE_AUTO, DISPLAY_MAX_TOKENS, DISPLAY_SCREEN_INDEX, BACKUP_DIR,
                BACKUP_KEEP, LANGUAGE, REDUCE_MOTION);
    }
}
