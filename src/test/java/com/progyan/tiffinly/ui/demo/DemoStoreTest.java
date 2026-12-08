package com.progyan.tiffinly.ui.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.progyan.tiffinly.menu.MenuItem;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The demo store: tokens per business date, real status rules, cart and file round-trip. */
class DemoStoreTest {

    private static final MenuItem MOMO = new MenuItem("i1", "c1", "Veg Momo", 8000, 0, true, false);
    private static final MenuItem TEA = new MenuItem("i2", "c1", "Milk Tea", 3000, 1, true, false);
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-12-08T06:00:00Z"), ZoneId.of("Asia/Kathmandu"));

    private Path file;
    private DemoStore store;

    @BeforeEach
    void createStore() throws IOException {
        Path dir = Files.createDirectories(Path.of("target", "demo-test", UUID.randomUUID().toString()));
        file = dir.resolve("demo-state.tsv");
        store = new DemoStore(file, CLOCK);
    }

    @Test
    void savesTheCartWithConsecutiveTokensForTheBusinessDate() {
        store.adjust(MOMO, 2);
        store.adjust(TEA, 1);

        assertEquals(19000, store.cartTotalPaisa());

        DemoOrder first = store.save("session-1", DemoPayment.CASH);

        assertEquals(1, first.token());
        assertEquals("001", first.tokenLabel());
        assertEquals("ORD-20261208-00001", first.orderNo());
        assertEquals(19000, first.totalPaisa());
        assertEquals(DemoStatus.PENDING, first.status());
        assertEquals(DemoPayment.CASH, first.payment());
        assertTrue(store.cart().isEmpty(), "saving clears the cart");

        store.adjust(MOMO, 1);
        DemoOrder second = store.save("session-1", DemoPayment.UNPAID);

        assertEquals(2, second.token(), "the next order on the same date takes the next token");
        assertEquals(2, store.orders().size());
    }

    @Test
    void followsTheStatusTransitionRules() {
        store.adjust(MOMO, 1);
        DemoOrder order = store.save("session-1", DemoPayment.CASH);

        assertThrows(DemoException.class, () -> store.setStatus(order.id(), DemoStatus.COMPLETED),
                "a pair that is not in the table is rejected");

        store.setStatus(order.id(), DemoStatus.READY);
        assertEquals(DemoStatus.READY, store.order(order.id()).orElseThrow().status());
        store.setStatus(order.id(), DemoStatus.COMPLETED);
        assertThrows(DemoException.class, () -> store.setStatus(order.id(), DemoStatus.READY),
                "completed orders are terminal");
    }

    @Test
    void persistsOrdersAndCartSoADemoCanResume() {
        store.adjust(MOMO, 2);
        store.save("session-1", DemoPayment.CASH);
        store.adjust(TEA, 3);

        DemoStore reopened = new DemoStore(file, CLOCK);

        assertEquals(1, reopened.orders().size());
        assertEquals(2, reopened.orders().getFirst().lines().getFirst().quantity());
        assertEquals(1, reopened.cart().size());
        assertEquals(9000, reopened.cartTotalPaisa());

        reopened.reset();

        assertTrue(new DemoStore(file, CLOCK).orders().isEmpty());
        assertTrue(new DemoStore(file, CLOCK).cart().isEmpty());
    }

    @Test
    void removesALineWhenItsQuantityReachesZero() {
        store.adjust(MOMO, 1);
        store.adjust(TEA, 1);

        store.change(MOMO.id(), -1);
        assertEquals(1, store.cart().size());

        store.setQuantity(TEA.id(), 0);
        assertTrue(store.cart().isEmpty());
        assertThrows(DemoException.class, () -> store.save("session-1", DemoPayment.CASH));
    }
}
