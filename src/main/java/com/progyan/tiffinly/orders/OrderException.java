package com.progyan.tiffinly.orders;

/**
 * A rejected order operation.
 *
 * <p>Carries a reason instead of user-facing text, so the UI maps it to the current
 * language.
 */
public class OrderException extends RuntimeException {

    public enum Reason {
        SESSION_REQUIRED,
        EMPTY_ORDER,
        QUANTITY_INVALID,
        ITEM_NOT_FOUND,
        ITEM_UNAVAILABLE,
        ZERO_TOTAL,
        TOTAL_OVERFLOW,
        NOT_FOUND,
        ILLEGAL_TRANSITION,
        STALE_STATUS,
        REASON_REQUIRED,
        UNPAID_CONFIRM_REQUIRED
    }

    private final Reason reason;

    public OrderException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
