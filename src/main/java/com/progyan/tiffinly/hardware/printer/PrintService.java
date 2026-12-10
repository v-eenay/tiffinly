package com.progyan.tiffinly.hardware.printer;

/**
 * The print queue as the UI sees it: failure state, reprint and a test page.
 *
 * <p>Nothing here runs on the JavaFX thread; call these off it.
 */
public interface PrintService {

    /** Recover interrupted jobs and start the single worker thread. Safe to call twice. */
    void start();

    /** Stop the worker; a job in flight stays {@code PRINTING} and is retried next start. */
    void stop();

    /** True when an order's latest print attempt failed and no later send succeeded. */
    boolean hasFailures();

    /** How many orders have a failed print with no later successful send. */
    int failedOrderCount();

    /** The stored reason of the latest failed job, or empty when none failed. */
    String lastFailureReason();

    /** Adds a reprint job for the order. The earlier job rows are never changed. */
    PrintJob reprint(String orderId);

    /** Sends a test page straight to the printer; no job row and no order. */
    void testPrint() throws PrinterException;

    /** Wakes the running worker so it looks at the queue now; starts nothing. */
    void wake();

    /** Puts every interrupted {@code PRINTING} job back to {@code PENDING}. */
    int recoverInterrupted();

    /**
     * One worker step: claim the oldest pending job, send it, and persist the result.
     *
     * @return false when nothing was pending
     */
    boolean processOneJob();
}
