package com.progyan.tiffinly.hardware.printer;

import com.progyan.tiffinly.common.Ids;
import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.settings.ReceiptMode;
import com.progyan.tiffinly.settings.SettingsService;
import com.progyan.tiffinly.settings.SettingsSnapshot;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * The single print worker and the durable queue behind it.
 *
 * <p>The worker claims one job at a time with a guarded status update, formats the
 * saved order, sends it off the database transaction, and stores {@code DONE} or the
 * failure. A failed send is retried at most three times in total, then stays
 * {@code FAILED} with its reason and the UI offers a reprint.
 *
 * <p>Hardware failure is never an order failure: nothing in this class touches an
 * order row, payment row or audit state. Jobs left {@code PENDING} or
 * {@code PRINTING} by a dead process are re-queued on start.
 */
@Service
public class PrintServiceImpl implements PrintService {

    private static final Logger LOG = LoggerFactory.getLogger(PrintServiceImpl.class);

    /** Total attempts per job, including the first one. */
    static final int MAX_ATTEMPTS = 3;
    private static final long RETRY_DELAY_MILLIS = 1_500;
    private static final long IDLE_WAIT_MILLIS = 500;

    private final JdbcPrintJobRepository repository;
    private final OrderService orders;
    private final PrinterGateway printer;
    private final SettingsService settings;
    private final Clock clock;
    private final ReceiptFormatter formatter = new ReceiptFormatter();

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "print-worker");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean();
    private final Object signal = new Object();
    private final AtomicBoolean failedOnLastJob = new AtomicBoolean();

    private volatile int failedOrders;

    PrintServiceImpl(JdbcPrintJobRepository repository, OrderService orders,
                     PrinterGateway printer, SettingsService settings, Clock clock) {
        this.repository = repository;
        this.orders = orders;
        this.printer = printer;
        this.settings = settings;
        this.clock = clock;
        refreshFailures();
    }

    @Override
    public void start() {
        if (!running.compareAndSet(false, true)) {
            wake();
            return;
        }
        int recovered = recoverInterrupted();
        if (recovered > 0) {
            LOG.info("Re-queued {} interrupted print job(s)", recovered);
        }
        refreshFailures();
        worker.submit(this::loop);
    }

    @Override
    public void stop() {
        // The loop is the only long-lived task, so clearing the flag is enough; the
        // daemon executor must stay usable for a later start in the same process.
        running.set(false);
        synchronized (signal) {
            signal.notifyAll();
        }
    }

    @Override
    public boolean hasFailures() {
        return failedOrders > 0;
    }

    @Override
    public int failedOrderCount() {
        return failedOrders;
    }

    @Override
    public String lastFailureReason() {
        try {
            String reason = repository.lastFailureReason();
            return reason == null ? "" : reason;
        } catch (RuntimeException failure) {
            LOG.warn("Could not read the last print failure", failure);
            return "";
        }
    }

    @Override
    public PrintJob reprint(String orderId) {
        // Throws when the order is gone, so no job points at a missing order.
        orders.order(orderId);
        String id = Ids.newId();
        repository.insert(id, orderId, PrintKind.REPRINT, now());
        wake();
        return repository.find(id).orElseThrow();
    }

    @Override
    public void testPrint() throws PrinterException {
        SettingsSnapshot current = settings.current();
        printer.print(formatter.testPage(current.businessName(), current.receiptFooter()));
    }

    @Override
    public void wake() {
        synchronized (signal) {
            signal.notifyAll();
        }
    }

    @Override
    public int recoverInterrupted() {
        int requeued = repository.requeueInterrupted(now());
        refreshFailures();
        return requeued;
    }

    @Override
    public boolean processOneJob() {
        Optional<PrintJob> pending = repository.oldestPending();
        if (pending.isEmpty()) {
            return false;
        }
        PrintJob job = pending.get();
        if (repository.claim(job.id(), now()) == 0) {
            return true;
        }
        try {
            printer.print(format(job));
            repository.finish(job.id(), PrintJobStatus.DONE, null, now());
            failedOnLastJob.set(false);
        } catch (Exception failure) {
            failedOnLastJob.set(true);
            int attempts = job.attempts() + 1;
            String reason = reason(failure);
            if (attempts >= MAX_ATTEMPTS) {
                repository.finish(job.id(), PrintJobStatus.FAILED, reason, now());
                LOG.warn("Print job {} failed after {} attempts: {}", job.id(), attempts, reason);
            } else {
                repository.retry(job.id(), now());
                LOG.info("Print job {} attempt {} failed, will retry: {}", job.id(), attempts, reason);
            }
        }
        refreshFailures();
        return true;
    }

    /** Wakes the worker after the order transaction commits; the row is the real queue. */
    @EventListener
    public void onJobQueued(PrintJobQueued event) {
        wake();
    }

    private ReceiptDocument format(PrintJob job) {
        SettingsSnapshot current = settings.current();
        ReceiptMode mode = current.receiptMode() == null ? ReceiptMode.DETAILED : current.receiptMode();
        Order order = orders.order(job.orderId());
        return formatter.format(order, mode, current.businessName(), current.receiptFooter());
    }

    private void loop() {
        while (running.get()) {
            try {
                if (!processOneJob()) {
                    waitForSignal(IDLE_WAIT_MILLIS);
                } else if (failedOnLastJob.get()) {
                    waitForSignal(RETRY_DELAY_MILLIS);
                }
            } catch (RuntimeException failure) {
                // A database or formatting fault must not kill the worker; leave the job
                // in PRINTING so the next start recovers it.
                LOG.warn("Print worker step failed", failure);
                waitForSignal(RETRY_DELAY_MILLIS);
            }
        }
    }

    private void waitForSignal(long millis) {
        synchronized (signal) {
            try {
                signal.wait(millis);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void refreshFailures() {
        try {
            failedOrders = repository.failedOrders();
        } catch (RuntimeException failure) {
            LOG.warn("Could not read the print failure count", failure);
        }
    }

    private static String reason(Exception failure) {
        String message = failure.getMessage();
        String text = message == null || message.isBlank()
                ? failure.getClass().getSimpleName()
                : message.trim();
        return text.length() > 300 ? text.substring(0, 300) : text;
    }

    private String now() {
        return OffsetDateTime.now(clock).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }
}
