package com.progyan.tiffinly.orders;

/**
 * The order side of the durable print queue.
 *
 * <p>The queue row is written by the same transaction that saves the order, so a
 * saved order always has its print job or none at all. The implementation lives in
 * {@code hardware.printer}; the order module only needs this port, because hardware
 * is downstream of commit and must not be imported by domain modules.
 */
public interface OrderPrintQueue {

    /**
     * Adds one print job for a freshly saved order, inside the caller's transaction,
     * or does nothing when auto-print is off.
     */
    void enqueueForOrder(String orderId);
}
