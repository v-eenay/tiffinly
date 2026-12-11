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

/**
 * The board's token set: three states in separate groups, one limit per group, the
 * committed-event moves and staleness.
 */
class CustomerBoardStateTest {

    @Test
    void showsTheThreeActiveStatesInTheirOwnGroups() {
        CustomerBoardState state = new CustomerBoardState();
        assertThat(state.seed(state.revision(), List.of(
                order(1, OrderStatus.PENDING),
                order(2, OrderStatus.PREPARING),
                order(3, OrderStatus.READY),
                order(4, OrderStatus.COMPLETED),
                order(5, OrderStatus.CANCELLED)))).isTrue();

        assertThat(state.visible(OrderStatus.READY, 10))
                .extracting(CustomerBoardState.Token::tokenNo).containsExactly(3);
        assertThat(state.visible(OrderStatus.PREPARING, 10))
                .extracting(CustomerBoardState.Token::tokenNo).containsExactly(2);
        assertThat(state.visible(OrderStatus.PENDING, 10))
                .extracting(CustomerBoardState.Token::tokenNo).containsExactly(1);
        assertThat(state.count(OrderStatus.READY)).isEqualTo(1);
        assertThat(state.count(OrderStatus.COMPLETED)).isZero();
        assertThat(state.isEmpty()).isFalse();
    }

    @Test
    void aMovePutsTheTokenInItsNewGroup() {
        CustomerBoardState state = new CustomerBoardState();
        state.seed(state.revision(), List.of(order(1, OrderStatus.PENDING)));

        state.onStatusChanged(new OrderStatusChanged("o1", 1, "ORD-1",
                OrderStatus.PENDING, OrderStatus.PREPARING));

        assertThat(state.count(OrderStatus.PENDING)).isZero();
        assertThat(state.visible(OrderStatus.PREPARING, 10))
                .extracting(CustomerBoardState.Token::orderId).containsExactly("o1");

        state.onStatusChanged(new OrderStatusChanged("o1", 1, "ORD-1",
                OrderStatus.PREPARING, OrderStatus.READY));

        assertThat(state.count(OrderStatus.PREPARING)).isZero();
        assertThat(state.visible(OrderStatus.READY, 10))
                .extracting(CustomerBoardState.Token::orderId).containsExactly("o1");
    }

    @Test
    void completionAndCancellationRemoveTheToken() {
        CustomerBoardState state = new CustomerBoardState();
        state.seed(state.revision(), List.of(
                order(1, OrderStatus.READY), order(2, OrderStatus.PREPARING)));

        state.onStatusChanged(new OrderStatusChanged("o1", 1, "ORD-1",
                OrderStatus.READY, OrderStatus.COMPLETED));
        state.onStatusChanged(new OrderStatusChanged("o2", 2, "ORD-2",
                OrderStatus.PREPARING, OrderStatus.CANCELLED));

        assertThat(state.isEmpty()).isTrue();
    }

    @Test
    void theLimitAppliesToEachGroupAndTheCountKeepsTheRest() {
        CustomerBoardState state = new CustomerBoardState();
        state.seed(state.revision(), List.of(
                order(1, OrderStatus.READY),
                order(2, OrderStatus.READY),
                order(3, OrderStatus.READY),
                order(4, OrderStatus.PENDING)));

        assertThat(state.visible(OrderStatus.READY, 2))
                .extracting(CustomerBoardState.Token::tokenNo).containsExactly(3, 2);
        assertThat(state.count(OrderStatus.READY)).isEqualTo(3);
        assertThat(state.visible(OrderStatus.PENDING, 2))
                .extracting(CustomerBoardState.Token::tokenNo).containsExactly(4);
    }

    @Test
    void aSnapshotThatRacedAnEventIsDropped() {
        CustomerBoardState state = new CustomerBoardState();
        state.seed(state.revision(), List.of(order(1, OrderStatus.READY)));

        // The read starts, then a newer event lands before the read returns.
        long readStartedAt = state.revision();
        state.onStatusChanged(new OrderStatusChanged("o9", 9, "ORD-9",
                OrderStatus.PENDING, OrderStatus.READY));

        assertThat(state.seed(readStartedAt, List.of(order(1, OrderStatus.READY)))).isFalse();
        assertThat(state.visible(OrderStatus.READY, 10))
                .extracting(CustomerBoardState.Token::tokenNo).containsExactly(9, 1);

        // A fresh read with the current revision replaces the set.
        assertThat(state.seed(state.revision(), List.of(order(4, OrderStatus.PENDING)))).isTrue();
        assertThat(state.count(OrderStatus.READY)).isZero();
        assertThat(state.visible(OrderStatus.PENDING, 10))
                .extracting(CustomerBoardState.Token::tokenNo).containsExactly(4);
    }

    @Test
    void everyChangeNotifiesTheListener() {
        CustomerBoardState state = new CustomerBoardState();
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
