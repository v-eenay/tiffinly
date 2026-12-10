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
 * The ready tokens the customer board shows, kept in memory and fed by committed
 * status events.
 *
 * <p>The first fill reads the database. A read that started before an event arrived
 * is stale, and {@link #seed(long, List)} rejects it, so a late snapshot can never
 * undo a newer event. Only {@code READY} orders are shown; leaving READY for any
 * state removes the token. The display limit is applied when the list is read, so a
 * change in Settings takes effect on the next repaint.
 */
@Component
public final class ReadyBoardState {

    /** One ready token; the order id is the identity. */
    public record Token(String orderId, int tokenNo, String orderNo) {
    }

    private final List<Token> ready = new ArrayList<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private long revision;

    /** Changes after every event, so a reader can tell whether its snapshot is stale. */
    public synchronized long revision() {
        return revision;
    }

    /**
     * Replaces the ready set from a database read that started at {@code revision}.
     *
     * @return false when an event arrived during the read; the snapshot is dropped
     */
    public synchronized boolean seed(long revision, List<Order> activeOrders) {
        if (revision != this.revision) {
            return false;
        }
        ready.clear();
        for (Order order : activeOrders) {
            if (order.status() == OrderStatus.READY) {
                ready.add(token(order));
            }
        }
        notifyListeners();
        return true;
    }

    /** A committed status change: a new ready token, or the removal of an old one. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public synchronized void onStatusChanged(OrderStatusChanged event) {
        revision++;
        ready.removeIf(token -> token.orderId().equals(event.orderId()));
        if (event.to() == OrderStatus.READY) {
            ready.add(new Token(event.orderId(), event.tokenNo(), event.orderNo()));
        }
        notifyListeners();
    }

    /** Ready tokens, newest first and capped by the display limit. */
    public synchronized List<Token> visible(int limit) {
        List<Token> newestFirst = new ArrayList<>(ready);
        newestFirst.sort((left, right) -> Integer.compare(right.tokenNo(), left.tokenNo()));
        int cap = Math.max(1, limit);
        return List.copyOf(newestFirst.subList(0, Math.min(cap, newestFirst.size())));
    }

    public synchronized boolean isEmpty() {
        return ready.isEmpty();
    }

    /** Called on the thread that changed the state, never on the FX thread by itself. */
    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    private void notifyListeners() {
        for (Runnable listener : listeners) {
            listener.run();
        }
    }

    private static Token token(Order order) {
        return new Token(order.id(), order.tokenNo(), order.orderNo());
    }
}
