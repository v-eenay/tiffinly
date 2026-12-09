package com.progyan.tiffinly.ui;

/**
 * One line of the POS cart: the menu item, its name and price at the time it was
 * added, and the quantity. The cart is UI state; nothing here is saved.
 */
public record CartLine(String itemId, String name, long unitPricePaisa, int quantity) {

    public long lineTotalPaisa() {
        return unitPricePaisa * quantity;
    }

    public CartLine withQuantity(int next) {
        return new CartLine(itemId, name, unitPricePaisa, next);
    }
}
