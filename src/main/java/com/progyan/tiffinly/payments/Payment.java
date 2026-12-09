package com.progyan.tiffinly.payments;

/**
 * One row of the append-only payment ledger.
 *
 * <p>{@code amountPaisa} always equals the order total at the moment of payment.
 * {@code cashSessionId} is the session that took the money, not the session that
 * created the order. Rows are never edited or deleted; a mistake is corrected by a
 * refund and a new payment.
 */
public record Payment(
        String id,
        String orderId,
        String cashSessionId,
        PaymentMethod method,
        long amountPaisa,
        String reference,
        String createdBy,
        String createdAt) {
}
