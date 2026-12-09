package com.progyan.tiffinly.payments;

/**
 * How a payment or refund was taken. The ledger stores this value; it never talks to a
 * provider, because digital payments are verified by staff and recorded by hand.
 *
 * <p>The constants mirror the {@code payments.method} check constraint. The settings
 * module has its own default-payment choice; the UI maps between the two and no other
 * module depends on this enum.
 */
public enum PaymentMethod {

    CASH,
    FONEPAY,
    ESEWA,
    KHALTI
}
