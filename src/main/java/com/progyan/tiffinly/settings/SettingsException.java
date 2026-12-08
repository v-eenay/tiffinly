package com.progyan.tiffinly.settings;

/** A settings value that cannot be stored; the UI maps the reason to a message. */
public class SettingsException extends RuntimeException {

    public enum Reason {
        NAME_REQUIRED,
        TOKENS_INVALID,
        KEEP_INVALID,
        LANGUAGE_UNSUPPORTED
    }

    private final Reason reason;

    public SettingsException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
