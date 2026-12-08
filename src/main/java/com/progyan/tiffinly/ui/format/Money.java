package com.progyan.tiffinly.ui.format;

import java.util.Locale;

/**
 * Money at the UI boundary: paisa in the model, NPR text on screen.
 *
 * <p>The unit comes from the caller because it is a language choice
 * ({@code Rs} in English, {@code रू} in Nepali). Amounts stay integer paisa
 * everywhere else; nothing here decides rounding, tax or totals.
 */
public final class Money {

    private Money() {
    }

    public static String npr(long paisa, String unit) {
        long rupees = paisa / 100;
        long remainder = Math.abs(paisa % 100);
        String sign = paisa < 0 ? "-" : "";
        return String.format(Locale.ROOT, "%s%s %,d.%02d", sign, unit, Math.abs(rupees), remainder);
    }
}
