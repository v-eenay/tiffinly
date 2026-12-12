package com.progyan.tiffinly.ui;

import com.progyan.tiffinly.orders.OrderStatusChanged;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Tells open screens when an order status change is committed.
 *
 * <p>The event is published inside the order transaction, so a rejected or rolled-back
 * change never reaches a screen. Listeners run on the thread that committed the change;
 * a view moves its work to the FX thread itself. The payload is not passed on, so each
 * screen reads the state it needs instead of trusting a copy.
 */
@Component
public final class OrderStatusUpdates {

    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onStatusChanged(OrderStatusChanged event) {
        for (Runnable listener : listeners) {
            listener.run();
        }
    }

    /** Called by a view when it is built; a view that is off screen ignores the call. */
    public void addListener(Runnable listener) {
        listeners.add(listener);
    }
}
