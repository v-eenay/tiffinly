package com.progyan.tiffinly.ui.board;

import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.OrderStatusChanged;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * The customer board's tokens, kept in memory and fed by committed status events.
 *
 * <p>Three states are shown: pending, preparing and ready. Only the token number and
 * the state reach the customer screen; names, prices and notes stay internal. The
 * first fill reads the database. A read that started before an event arrived is
 * stale, and {@link #seed(long, List)} rejects it, so a late snapshot can never undo
 * a newer event. A token moves between groups on a committed change, and leaves on
 * completion or cancellation. The display limit is applied per state when the list
 * is read, so a change in Settings takes effect on the next repaint.
 */
@Component
public final class CustomerBoardState {

    /** The states the customer board shows, and the order the board draws them. */
    public static final List<OrderStatus> SHOWN = List.of(
            OrderStatus.READY, OrderStatus.PREPARING, OrderStatus.PENDING);

    /** One token; the order id is the identity, the state picks its group. */
    public record Token(String orderId, int tokenNo, OrderStatus status) {
    }

    private final List<Token> active = new ArrayList<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private long revision;

    /** Changes after every event, so a reader can tell whether its snapshot is stale. */
    public synchronized long revision() {
        return revision;
    }

    /**
     * Replaces the token set from a database read that started at {@code revision}.
     *
     * @return false when an event arrived during the read; the snapshot is dropped
     */
    public synchronized boolean seed(long revision, List<Order> activeOrders) {
        if (revision != this.revision) {
            return false;
        }
        active.clear();
        for (Order order : activeOrders) {
            if (shows(order.status())) {
                active.add(new Token(order.id(), order.tokenNo(), order.status()));
            }
        }
        notifyListeners();
        return true;
    }

    /** A committed status change: add a token, move it to its group, or remove it. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public synchronized void onStatusChanged(OrderStatusChanged event) {
        revision++;
        active.removeIf(token -> token.orderId().equals(event.orderId()));
        if (shows(event.to())) {
            active.add(new Token(event.orderId(), event.tokenNo(), event.to()));
        }
        notifyListeners();
    }

    /** Tokens in one state, newest first and capped by the display limit. */
    public synchronized List<Token> visible(OrderStatus status, int limit) {
        List<Token> newestFirst = new ArrayList<>();
        for (Token token : active) {
            if (token.status() == status) {
                newestFirst.add(token);
            }
        }
        newestFirst.sort((left, right) -> Integer.compare(right.tokenNo(), left.tokenNo()));
        int cap = Math.max(1, limit);
        return List.copyOf(newestFirst.subList(0, Math.min(cap, newestFirst.size())));
    }

    /** All tokens in one state, including the ones the limit hides. */
    public synchronized int count(OrderStatus status) {
        int count = 0;
        for (Token token : active) {
            if (token.status() == status) {
                count++;
            }
        }
        return count;
    }

    public synchronized boolean isEmpty() {
        return active.isEmpty();
    }

    /** Called on the thread that changed the state, never on the FX thread by itself. */
    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    private static boolean shows(OrderStatus status) {
        return status == OrderStatus.PENDING
                || status == OrderStatus.PREPARING
                || status == OrderStatus.READY;
    }

    private void notifyListeners() {
        for (Runnable listener : listeners) {
            listener.run();
        }
    }
}
