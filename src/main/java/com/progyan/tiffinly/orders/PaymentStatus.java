package com.progyan.tiffinly.orders;

/**
 * Cached payment state of an order. The ledger appends payments and refunds and keeps
 * this value in step in the same transaction.
 */
public enum PaymentStatus {

    UNPAID,
    PAID,
    REFUNDED
}
