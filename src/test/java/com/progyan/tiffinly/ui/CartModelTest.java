package com.progyan.tiffinly.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.progyan.tiffinly.menu.MenuItem;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The POS cart: one line per item, quantities, removal and the total in paisa. */
class CartModelTest {

    private static final MenuItem MOMO = new MenuItem("i1", "c1", "Momo", 8000, 0, true, false);
    private static final MenuItem TEA = new MenuItem("i2", "c1", "Tea", 3000, 1, true, false);

    @Test
    void keepsOneLinePerItemAndTotalsInPaisa() {
        CartModel cart = new CartModel();

        cart.add(MOMO);
        cart.add(MOMO);
        cart.add(TEA);

        assertFalse(cart.isEmpty());
        assertEquals(2, cart.lines().size());
        assertEquals(List.of(2, 1), cart.lines().stream().map(CartLine::quantity).toList());
        assertEquals(19000, cart.totalPaisa());
    }

    @Test
    void changingAQuantityToZeroRemovesTheLine() {
        CartModel cart = new CartModel();
        cart.add(MOMO);
        cart.add(TEA);

        cart.change(MOMO.id(), -1);

        assertEquals(List.of("i2"), cart.lines().stream().map(CartLine::itemId).toList());
        cart.setQuantity(TEA.id(), 0);
        assertTrue(cart.isEmpty());
        assertEquals(0, cart.totalPaisa());
    }

    @Test
    void linesIsASnapshotThatTheWorkerCanUse() {
        CartModel cart = new CartModel();
        cart.add(MOMO);
        List<CartLine> snapshot = cart.lines();

        cart.clear();
        cart.add(TEA);

        assertEquals(1, snapshot.size(), "the snapshot does not follow later cart edits");
        assertEquals("i1", snapshot.getFirst().itemId());
        assertFalse(cart.isEmpty());
    }
}
