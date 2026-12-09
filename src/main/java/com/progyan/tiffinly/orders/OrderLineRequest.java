package com.progyan.tiffinly.orders;

/**
 * One requested menu item and quantity in a new order. The service loads the
 * authoritative name and price.
 */
public record OrderLineRequest(String menuItemId, int quantity) {
}
