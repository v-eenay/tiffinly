package com.progyan.tiffinly.hardware.audio;

import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.OrderStatusChanged;
import com.progyan.tiffinly.settings.SettingsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Queues the ready announcement after a committed move to {@code READY}, when the
 * branch setting allows it.
 *
 * <p>The announcement never runs inside the transaction and never changes the order.
 * Silence is allowed: a speaker failure shows as a small warning and the operator can
 * press Announce again.
 */
@Component
class OrderReadyAnnouncer {

    private static final Logger LOG = LoggerFactory.getLogger(OrderReadyAnnouncer.class);

    private final AnnouncementService announcements;
    private final SettingsService settings;

    OrderReadyAnnouncer(AnnouncementService announcements, SettingsService settings) {
        this.announcements = announcements;
        this.settings = settings;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onStatusChanged(OrderStatusChanged event) {
        if (event.to() != OrderStatus.READY) {
            return;
        }
        if (!settings.current().announceAuto()) {
            return;
        }
        // This runs after the commit. A failure here must never travel back to the
        // caller, or a saved status change would look like a failed one.
        try {
            announcements.announce(event.tokenNo());
        } catch (RuntimeException failure) {
            LOG.warn("Could not queue the announcement for token {}", event.tokenNo(), failure);
        }
    }
}
