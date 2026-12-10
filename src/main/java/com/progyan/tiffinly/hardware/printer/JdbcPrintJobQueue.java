package com.progyan.tiffinly.hardware.printer;

import com.progyan.tiffinly.common.Ids;
import com.progyan.tiffinly.orders.OrderPrintQueue;
import com.progyan.tiffinly.settings.ReceiptMode;
import com.progyan.tiffinly.settings.SettingsService;
import com.progyan.tiffinly.settings.SettingsSnapshot;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Writes the job row in the order transaction, then wakes the worker after commit.
 *
 * <p>Decided 2026-12-09: with auto-print off no job is created at all, so startup
 * recovery can never print work the operator suppressed. The job kind follows the
 * receipt mode: {@code TOKEN_ONLY} makes a {@code TOKEN} job, otherwise {@code RECEIPT}.
 */
@Service
public class JdbcPrintJobQueue implements OrderPrintQueue {

    private final JdbcPrintJobRepository repository;
    private final SettingsService settings;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    JdbcPrintJobQueue(JdbcPrintJobRepository repository, SettingsService settings,
                      ApplicationEventPublisher events, Clock clock) {
        this.repository = repository;
        this.settings = settings;
        this.events = events;
        this.clock = clock;
    }

    @Override
    public void enqueueForOrder(String orderId) {
        SettingsSnapshot current = settings.current();
        if (!current.printAuto()) {
            return;
        }
        PrintKind kind = current.receiptMode() == ReceiptMode.TOKEN_ONLY
                ? PrintKind.TOKEN
                : PrintKind.RECEIPT;
        repository.insert(Ids.newId(), orderId, kind, now());
        wakeAfterCommit();
    }

    private void wakeAfterCommit() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            events.publishEvent(new PrintJobQueued());
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                events.publishEvent(new PrintJobQueued());
            }
        });
    }

    private String now() {
        return OffsetDateTime.now(clock).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }
}
