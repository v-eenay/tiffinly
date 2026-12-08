package com.progyan.tiffinly.ui.shell;

/**
 * The seven screens of the application, in rail order.
 *
 * <p>Each carries its resource-bundle label key, a rail glyph and the digit of
 * its {@code Ctrl+&lt;digit&gt;} shortcut.
 */
public enum ViewId {

    POS("nav.pos", "\u25A6", 1),
    ORDERS("nav.orders", "\u2630", 2),
    KITCHEN("nav.kitchen", "\u2668", 3),
    CASH("nav.cash", "\u20A8", 4),
    REPORTS("nav.reports", "\u25A4", 5),
    MENU("nav.menu", "\u2261", 6),
    SETTINGS("nav.settings", "\u2699", 7);

    private final String labelKey;
    private final String glyph;
    private final int digit;

    ViewId(String labelKey, String glyph, int digit) {
        this.labelKey = labelKey;
        this.glyph = glyph;
        this.digit = digit;
    }

    public String labelKey() {
        return labelKey;
    }

    public String glyph() {
        return glyph;
    }

    public int digit() {
        return digit;
    }
}
