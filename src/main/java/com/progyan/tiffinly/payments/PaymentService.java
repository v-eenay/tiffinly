package com.progyan.tiffinly.payments;

import java.util.List;
import java.util.Optional;

/**
 * The payment and refund ledger, and the cached order payment status it keeps in step.
 *
 * <p>Only full payments and full refunds exist. The amount comes from the saved order
 * total, never from the caller. Every write needs an open cash session, appends a new
 * ledger row, updates the order's {@code payment_status} under a guard, and writes an
 * audit row in the same transaction.
 */
public interface PaymentService {

    /**
     * Records a full payment for the order and marks it {@code PAID}.
     *
     * @param reference free text for a digital payment; ignored for cash
     * @throws PaymentException with {@code ORDER_CANCELLED} for a cancelled order
     */
    Payment pay(String orderId, PaymentMethod method, String reference);

    /** Refunds the order's single active payment in full, with the original method. */
    Refund refund(String orderId, String reason);

    /** The payment that has no refund yet, if there is one. */
    Optional<Payment> activePayment(String orderId);

    /** Every payment row for the order, oldest first. */
    List<Payment> payments(String orderId);

    /** Every refund row for the order, oldest first. */
    List<Refund> refunds(String orderId);
}
