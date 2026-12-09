package com.progyan.tiffinly.orders;

/**
 * The order state machine from {@code wiki/domain.md}. Payment status is a separate
 * axis and does not restrict these moves, except for the explicit unpaid-completion
 * confirmation.
 */
public enum OrderStatus {

    PENDING,
    PREPARING,
    READY,
    COMPLETED,
    CANCELLED;

    public boolean canMoveTo(OrderStatus next) {
        return switch (this) {
            case PENDING -> next == PREPARING || next == READY || next == CANCELLED;
            case PREPARING -> next == READY || next == PENDING || next == CANCELLED;
            case READY -> next == COMPLETED || next == PREPARING || next == CANCELLED;
            case COMPLETED, CANCELLED -> false;
        };
    }

    public boolean terminal() {
        return this == COMPLETED || this == CANCELLED;
    }
}
