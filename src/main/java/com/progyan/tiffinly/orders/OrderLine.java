package com.progyan.tiffinly.orders;

/**
 * A saved order line. The name and unit price are snapshots: later menu edits never
 * change them.
 */
public record OrderLine(
        String id,
        String menuItemId,
        String itemName,
        long unitPricePaisa,
        int quantity,
        long lineTotalPaisa) {
}
