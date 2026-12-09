package com.progyan.tiffinly.payments;

/**
 * One row of the append-only refund ledger.
 *
 * <p>A refund copies the original payment's method and full amount and always carries
 * a reason. Its {@code cashSessionId} is the session that gave the money back, which
 * may differ from the session that took the payment.
 */
public record Refund(
        String id,
        String paymentId,
        String orderId,
        String cashSessionId,
        PaymentMethod method,
        long amountPaisa,
        String reason,
        String createdBy,
        String createdAt) {
}
