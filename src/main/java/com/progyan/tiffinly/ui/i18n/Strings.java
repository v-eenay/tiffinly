package com.progyan.tiffinly.ui.i18n;

import com.progyan.tiffinly.ui.format.Money;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.StringBinding;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.SimpleObjectProperty;

import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

/**
 * The UI's single source of user-visible text.
 *
 * <p>English is the default; Nepali is the second language. Views never hold
 * literal strings: they bind a label to {@link #bind(String)}, so switching the
 * locale relabels live without rebuilding the screen.
 */
public final class Strings {

    private static final String BASE_NAME = "ui.i18n.messages";

    private static final List<Locale> SUPPORTED = List.of(Locale.ENGLISH, Locale.forLanguageTag("ne"));

    private final ObjectProperty<Locale> locale;

    public Strings() {
        this(initialLocale());
    }

    public Strings(Locale initial) {
        this.locale = new SimpleObjectProperty<>(normalise(initial));
    }

    /** Supported locales, in the order the language switch shows them. */
    public static List<Locale> supported() {
        return SUPPORTED;
    }

    /**
     * Development override only: {@code -Dtiffinly.ui.language=ne} starts the UI
     * in Nepali so the non-default language can be checked without clicking.
     */
    private static Locale initialLocale() {
        return Locale.forLanguageTag(System.getProperty("tiffinly.ui.language", "en"));
    }

    private static Locale normalise(Locale locale) {
        if (locale == null) {
            return Locale.ENGLISH;
        }
        return SUPPORTED.stream()
                .filter(supported -> supported.getLanguage().equals(locale.getLanguage()))
                .findFirst()
                .orElse(Locale.ENGLISH);
    }

    public Locale locale() {
        return locale.get();
    }

    public ReadOnlyObjectProperty<Locale> localeProperty() {
        return locale;
    }

    public void setLocale(Locale next) {
        locale.set(normalise(next));
    }

    public String text(String key) {
        return bundle(locale.get()).getString(key);
    }

    /** Money text for the current language: the unit and grouping follow the language. */
    public String money(long paisa) {
        boolean lakh = "ne".equals(locale.get().getLanguage());
        return Money.npr(paisa, text("money.prefix"), lakh);
    }

    /** A label text that follows the current locale. */
    public StringBinding bind(String key) {
        return Bindings.createStringBinding(() -> text(key), locale);
    }

    private ResourceBundle bundle(Locale requested) {
        return ResourceBundle.getBundle(BASE_NAME, requested, Strings.class.getClassLoader());
    }
}
