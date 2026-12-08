package com.progyan.tiffinly.ui.demo;

/**
 * Preparation state of a demo order, with the transitions from
 * {@code wiki/domain.md}. Demo orders follow the real rules so the walkthrough
 * teaches them; nothing here is authoritative for saved orders.
 */
public enum DemoStatus {

    PENDING,
    PREPARING,
    READY,
    COMPLETED,
    CANCELLED;

    public boolean canMoveTo(DemoStatus next) {
        return switch (this) {
            case PENDING -> next == PREPARING || next == READY || next == CANCELLED;
            case PREPARING -> next == READY || next == PENDING || next == CANCELLED;
            case READY -> next == COMPLETED || next == PREPARING || next == CANCELLED;
            case COMPLETED, CANCELLED -> false;
        };
    }

    /** Still being prepared or waiting for collection; the Orders screen's active set. */
    public boolean active() {
        return this == PENDING || this == PREPARING || this == READY;
    }
}
