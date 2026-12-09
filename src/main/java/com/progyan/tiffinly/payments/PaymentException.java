package com.progyan.tiffinly.payments;

/**
 * A rejected payment or refund.
 *
 * <p>Carries a reason instead of user-facing text, so the UI maps it to the current
 * language.
 */
public class PaymentException extends RuntimeException {

    public enum Reason {
        ORDER_NOT_FOUND,
        SESSION_REQUIRED,
        ORDER_CANCELLED,
        ALREADY_PAID,
        NOT_PAID,
        ACTIVE_PAYMENT_MISSING,
        REASON_REQUIRED,
        METHOD_REQUIRED,
        STATUS_CONFLICT,
        BUSY
    }

    private final Reason reason;

    public PaymentException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
