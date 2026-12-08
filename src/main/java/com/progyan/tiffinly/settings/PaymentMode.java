package com.progyan.tiffinly.settings;

/**
 * Payment methods an order can use. {@code UNPAID} is a payment status, not a
 * method, so it is not part of this choice.
 */
public enum PaymentMode {

    CASH,
    FONEPAY,
    ESEWA,
    KHALTI
}
