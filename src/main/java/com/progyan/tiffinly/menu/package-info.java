/**
 * Menu catalog: categories and items, ordering, availability, archiving, pricing and
 * the in-memory menu cache that is invalidated on every menu write.
 *
 * <p>Exposes an application service interface to {@code orders} and {@code ui};
 * repositories and SQL stay package-private. See {@code wiki/domain.md}.
 */
package com.progyan.tiffinly.menu;
