package com.progyan.tiffinly.ui.i18n;

import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.ResourceBundle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class BundlesTest {

    @Test
    void bothLanguagesDefineTheSameKeys() {
        ResourceBundle english = ResourceBundle.getBundle("ui.i18n.messages", Locale.ENGLISH);
        ResourceBundle nepali = ResourceBundle.getBundle("ui.i18n.messages", Locale.forLanguageTag("ne"));

        assertEquals(english.keySet(), nepali.keySet());
        assertEquals("POS", english.getString("nav.pos"));
        assertEquals("बिक्री", nepali.getString("nav.pos"));
        assertNotEquals(english.getString("pos.total"), nepali.getString("pos.total"));
        assertFalse(nepali.getString("reports.empty").isBlank());
        assertNotEquals(english.getString("reports.range.custom"),
                nepali.getString("reports.range.custom"));
    }

    @Test
    void anUnknownLocaleFallsBackToEnglish() {
        Strings strings = new Strings(Locale.GERMAN);
        assertEquals(Locale.ENGLISH, strings.locale());
        assertEquals("POS", strings.text("nav.pos"));
    }
}
