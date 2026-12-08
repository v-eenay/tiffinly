package com.progyan.tiffinly.ui.shell;

import com.progyan.tiffinly.ui.icons.Icon;

/**
 * The seven screens of the application, in rail order.
 *
 * <p>Each carries its resource-bundle label key, its Lucide icon and the digit of
 * its {@code Ctrl+&lt;digit&gt;} shortcut.
 */
public enum ViewId {

    POS("nav.pos", Icon.CART, 1),
    ORDERS("nav.orders", Icon.CLIPBOARD_LIST, 2),
    KITCHEN("nav.kitchen", Icon.CHEF_HAT, 3),
    CASH("nav.cash", Icon.BANKNOTE, 4),
    REPORTS("nav.reports", Icon.CHART_COLUMN, 5),
    MENU("nav.menu", Icon.UTENSILS, 6),
    SETTINGS("nav.settings", Icon.SETTINGS, 7);

    private final String labelKey;
    private final Icon icon;
    private final int digit;

    ViewId(String labelKey, Icon icon, int digit) {
        this.labelKey = labelKey;
        this.icon = icon;
        this.digit = digit;
    }

    public String labelKey() {
        return labelKey;
    }

    public Icon icon() {
        return icon;
    }

    public int digit() {
        return digit;
    }
}
