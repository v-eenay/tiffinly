package com.progyan.tiffinly.ui.board;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.progyan.tiffinly.menu.MenuItem;
import com.progyan.tiffinly.ui.demo.DemoOrder;
import com.progyan.tiffinly.ui.demo.DemoPayment;
import com.progyan.tiffinly.ui.demo.DemoStatus;
import com.progyan.tiffinly.ui.demo.DemoStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Which orders reach the customer board, in which order, and how many. */
class BoardWindowTest {

    private static final MenuItem MOMO = new MenuItem("i1", "c1", "Veg Momo", 8000, 0, true, false);

    @Test
    void keepsReadyOrdersNewestFirstUpToTheDisplayLimit() throws IOException {
        DemoStore demo = store();
        for (int index = 0; index < 8; index++) {
            demo.adjust(MOMO, 1);
            DemoOrder order = demo.save("session-1", DemoPayment.CASH);
            demo.setStatus(order.id(), DemoStatus.READY);
        }
        demo.adjust(MOMO, 1);
        demo.save("session-1", DemoPayment.CASH);

        List<DemoOrder> ready = BoardWindow.readyOrders(demo, 6);

        assertEquals(6, ready.size(), "the display limit caps the board");
        assertEquals("008", ready.getFirst().tokenLabel(), "the newest ready token comes first");
        assertEquals("003", ready.getLast().tokenLabel());
    }

    private static DemoStore store() throws IOException {
        Path dir = Files.createDirectories(
                Path.of("target", "board-test", UUID.randomUUID().toString()));
        return new DemoStore(dir.resolve("demo-state.tsv"), Clock.systemDefaultZone());
    }
}
