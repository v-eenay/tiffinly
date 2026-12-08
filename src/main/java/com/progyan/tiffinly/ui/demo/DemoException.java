package com.progyan.tiffinly.ui.demo;

/** A rejected demo-store operation; the UI maps the reason to a message. */
public class DemoException extends RuntimeException {

    public enum Reason {
        EMPTY_CART,
        NOT_FOUND,
        NOT_ALLOWED
    }

    private final Reason reason;

    public DemoException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
