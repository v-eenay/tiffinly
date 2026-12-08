package com.progyan.tiffinly.cash;

/**
 * A rejected cash-session operation.
 *
 * <p>Carries a reason rather than a message: the service stays free of user-facing
 * text and the UI maps the reason to the current language.
 */
public class CashException extends RuntimeException {

    public enum Reason {
        FLOAT_INVALID,
        COUNT_INVALID,
        ALREADY_OPEN,
        NOT_FOUND,
        ALREADY_CLOSED
    }

    private final Reason reason;

    public CashException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
