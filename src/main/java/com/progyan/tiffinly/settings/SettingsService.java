package com.progyan.tiffinly.settings;

/**
 * Per-branch settings: defaults from code, stored values from the {@code settings}
 * table.
 *
 * <p>{@link #current()} reads an in-memory snapshot, safe to call on the FX thread;
 * the database is touched only when settings are loaded once and when they are
 * saved. Language is separate because it applies immediately.
 */
public interface SettingsService {

    SettingsSnapshot current();

    /** Stored language code, {@code en} or {@code ne}. */
    String language();

    /** Validates and stores the snapshot, then refreshes {@link #current()}. */
    SettingsSnapshot save(SettingsSnapshot next);

    /** Stores the interface language. */
    void saveLanguage(String languageCode);

    /** Whether the user asked for no animation. */
    boolean reduceMotion();

    /** Stores the reduced-motion choice; it applies at once, like the language. */
    void saveReduceMotion(boolean reduced);
}
