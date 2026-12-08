package com.progyan.tiffinly.menu;

/**
 * A rejected menu operation.
 *
 * <p>Carries a reason rather than a message: the service stays free of
 * user-facing text and the UI maps the reason to the current language.
 */
public class MenuException extends RuntimeException {

    public enum Reason {
        NAME_REQUIRED,
        DUPLICATE_NAME,
        PRICE_INVALID,
        NOT_FOUND
    }

    private final Reason reason;

    public MenuException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
