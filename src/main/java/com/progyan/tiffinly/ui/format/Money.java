package com.progyan.tiffinly.ui.format;

import java.math.BigDecimal;
import java.math.RoundingMode;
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
        return npr(paisa, unit, false);
    }

    /**
     * @param lakhGrouping true for the Nepali 1,23,456.00 grouping, false for 123,456.00
     */
    public static String npr(long paisa, String unit, boolean lakhGrouping) {
        long rupees = paisa / 100;
        long remainder = Math.abs(paisa % 100);
        String sign = paisa < 0 ? "-" : "";
        String grouped = lakhGrouping
                ? groupLakh(Math.abs(rupees))
                : String.format(Locale.ROOT, "%,d", Math.abs(rupees));
        return String.format(Locale.ROOT, "%s%s %s.%02d", sign, unit, grouped, remainder);
    }

    /** 123456 becomes 1,23,456: the last three digits, then pairs. */
    private static String groupLakh(long rupees) {
        String digits = Long.toString(rupees);
        if (digits.length() <= 3) {
            return digits;
        }
        String lastThree = digits.substring(digits.length() - 3);
        String rest = digits.substring(0, digits.length() - 3);
        StringBuilder grouped = new StringBuilder();
        int end = rest.length();
        while (end > 2) {
            grouped.insert(0, "," + rest.substring(end - 2, end));
            end -= 2;
        }
        grouped.insert(0, rest.substring(0, end));
        return grouped + "," + lastThree;
    }

    /**
     * Rupees typed by the operator to exact paisa; no floating point.
     *
     * @throws ArithmeticException or {@link NumberFormatException} when the text is
     *     not a plain amount with at most two decimals
     */
    public static long parsePaisa(String text) {
        return new BigDecimal(text.trim())
                .movePointRight(2)
                .setScale(0, RoundingMode.UNNECESSARY)
                .longValueExact();
    }
}
