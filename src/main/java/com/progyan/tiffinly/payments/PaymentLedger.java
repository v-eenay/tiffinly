package com.progyan.tiffinly.payments;

/**
 * Writes one full payment row and its audit row. The caller must already be inside a
 * write transaction, so the payment lands with the order it belongs to.
 *
 * <p>No validation and no status update: the caller owns both. The amount always comes
 * from the saved order total, never from the UI.
 */
public interface PaymentLedger {

    /** Inserts the ledger row for the amount and returns it. */
    Payment record(String orderId, long amountPaisa, PaymentMethod method, String reference,
                   String sessionId);
}
