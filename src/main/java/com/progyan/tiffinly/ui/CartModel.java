package com.progyan.tiffinly.ui;

import com.progyan.tiffinly.menu.MenuItem;
import java.util.ArrayList;
import java.util.List;

/**
 * The POS cart: UI state, not a saved order.
 *
 * <p>The same item stays one line with a growing quantity. Prices are copied when the
 * item is added so the shown total matches the saved order snapshot. The class is
 * plain Java and works on the FX thread only; saving takes a copy of the lines before
 * it leaves the thread.
 */
public final class CartModel {

    private final List<CartLine> lines = new ArrayList<>();

    /** A copy, safe to pass to a worker thread. */
    public List<CartLine> lines() {
        return List.copyOf(lines);
    }

    public boolean isEmpty() {
        return lines.isEmpty();
    }

    public long totalPaisa() {
        return lines.stream().mapToLong(CartLine::lineTotalPaisa).sum();
    }

    /** Adds one of the item, or raises the quantity of its existing line. */
    public void add(MenuItem item) {
        for (int index = 0; index < lines.size(); index++) {
            CartLine line = lines.get(index);
            if (line.itemId().equals(item.id())) {
                lines.set(index, line.withQuantity(line.quantity() + 1));
                return;
            }
        }
        lines.add(new CartLine(item.id(), item.name(), item.pricePaisa(), 1));
    }

    public void change(String itemId, int delta) {
        for (int index = 0; index < lines.size(); index++) {
            CartLine line = lines.get(index);
            if (line.itemId().equals(itemId)) {
                setQuantity(index, line.quantity() + delta);
                return;
            }
        }
    }

    public void setQuantity(String itemId, int quantity) {
        for (int index = 0; index < lines.size(); index++) {
            if (lines.get(index).itemId().equals(itemId)) {
                setQuantity(index, quantity);
                return;
            }
        }
    }

    public void clear() {
        lines.clear();
    }

    /** Zero or less removes the line. */
    private void setQuantity(int index, int quantity) {
        if (quantity <= 0) {
            lines.remove(index);
        } else {
            lines.set(index, lines.get(index).withQuantity(quantity));
        }
    }
}
