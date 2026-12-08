package com.progyan.tiffinly.menu;

/**
 * A menu item as the service returns it. Prices are integer paisa.
 *
 * <p>An unavailable or archived item cannot be added to a new order; an
 * unavailable item stays visible but disabled on the POS.
 */
public record MenuItem(
        String id,
        String categoryId,
        String name,
        long pricePaisa,
        int sortOrder,
        boolean available,
        boolean archived) {
}
