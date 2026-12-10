package com.progyan.tiffinly.ui.board;

import static org.assertj.core.api.Assertions.assertThat;

import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderLine;
import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.OrderStatusChanged;
import com.progyan.tiffinly.orders.PaymentStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** The board's ready set: one seed, committed events, newest first, the limit and staleness. */
class ReadyBoardStateTest {

    @Test
    void showsOnlyReadyOrdersNewestFirstUpToTheLimit() {
        ReadyBoardState state = new ReadyBoardState();
        assertThat(state.seed(state.revision(), List.of(
                order(1, OrderStatus.READY),
                order(2, OrderStatus.PENDING),
                order(3, OrderStatus.READY)))).isTrue();

        assertThat(state.visible(10)).extracting(ReadyBoardState.Token::tokenNo)
                .containsExactly(3, 1);
        assertThat(state.visible(1)).extracting(ReadyBoardState.Token::tokenNo)
                .containsExactly(3);
        assertThat(state.isEmpty()).isFalse();
    }

    @Test
    void aReadyEventAddsATokenAndLeavingReadyRemovesIt() {
        ReadyBoardState state = new ReadyBoardState();
        state.seed(state.revision(), List.of(order(1, OrderStatus.READY)));

        state.onStatusChanged(new OrderStatusChanged("o2", 2, "ORD-2",
                OrderStatus.PENDING, OrderStatus.READY));
        assertThat(state.visible(10)).extracting(ReadyBoardState.Token::tokenNo)
                .containsExactly(2, 1);

        state.onStatusChanged(new OrderStatusChanged("o1", 1, "ORD-1",
                OrderStatus.READY, OrderStatus.PREPARING));
        assertThat(state.visible(10)).extracting(ReadyBoardState.Token::orderId)
                .containsExactly("o2");

        state.onStatusChanged(new OrderStatusChanged("o2", 2, "ORD-2",
                OrderStatus.READY, OrderStatus.COMPLETED));
        assertThat(state.isEmpty()).isTrue();
    }

    @Test
    void aSnapshotThatRacedAnEventIsDropped() {
        ReadyBoardState state = new ReadyBoardState();
        state.seed(state.revision(), List.of(order(1, OrderStatus.READY)));

        // The read starts, then a newer event lands before the read returns.
        long readStartedAt = state.revision();
        state.onStatusChanged(new OrderStatusChanged("o9", 9, "ORD-9",
                OrderStatus.PENDING, OrderStatus.READY));

        assertThat(state.seed(readStartedAt, List.of(order(1, OrderStatus.READY)))).isFalse();
        assertThat(state.visible(10)).extracting(ReadyBoardState.Token::tokenNo)
                .containsExactly(9, 1);

        // A fresh read with the current revision replaces the set.
        assertThat(state.seed(state.revision(), List.of(order(4, OrderStatus.READY)))).isTrue();
        assertThat(state.visible(10)).extracting(ReadyBoardState.Token::tokenNo)
                .containsExactly(4);
    }

    @Test
    void everyChangeNotifiesTheListener() {
        ReadyBoardState state = new ReadyBoardState();
        AtomicInteger calls = new AtomicInteger();
        state.addListener(calls::incrementAndGet);

        state.seed(state.revision(), List.of());
        state.onStatusChanged(new OrderStatusChanged("o1", 1, "ORD-1",
                OrderStatus.PENDING, OrderStatus.READY));

        assertThat(calls.get()).isEqualTo(2);
    }

    private static Order order(int token, OrderStatus status) {
        return new Order("o" + token, LocalDate.of(2026, 12, 10), token,
                "ORD-" + token, status, PaymentStatus.PAID, 8000, null, "s1",
                "2026-12-10T09:00:00+05:45", "2026-12-10T09:00:00+05:45",
                status == OrderStatus.READY ? "2026-12-10T09:05:00+05:45" : null,
                null, null,
                List.of(new OrderLine("o" + token + "-l1", "i1", "Veg Momo", 8000, 1, 8000)));
    }
}
