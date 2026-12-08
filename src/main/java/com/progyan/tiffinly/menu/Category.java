package com.progyan.tiffinly.menu;

/**
 * A menu category as the service returns it.
 *
 * <p>{@code available} hides the category and its items from new orders;
 * {@code archived} retires it and its items. They are different states, as for
 * items.
 */
public record Category(
        String id,
        String name,
        int sortOrder,
        boolean available,
        boolean archived) {
}
