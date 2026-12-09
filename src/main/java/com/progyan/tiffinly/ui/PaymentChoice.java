package com.progyan.tiffinly.ui;

import com.progyan.tiffinly.payments.PaymentMethod;
import com.progyan.tiffinly.settings.PaymentMode;

/**
 * The POS payment bar: unpaid, or one of the ledger methods. The label comes from the
 * bundle so both languages use the same list.
 */
public enum PaymentChoice {

    UNPAID("pay.unpaid", null),
    CASH("pay.cash", PaymentMethod.CASH),
    FONEPAY("pay.fonepay", PaymentMethod.FONEPAY),
    ESEWA("pay.esewa", PaymentMethod.ESEWA),
    KHALTI("pay.khalti", PaymentMethod.KHALTI);

    private final String labelKey;
    private final PaymentMethod method;

    PaymentChoice(String labelKey, PaymentMethod method) {
        this.labelKey = labelKey;
        this.method = method;
    }

    public String labelKey() {
        return labelKey;
    }

    /** The ledger method, or null for an unpaid order. */
    public PaymentMethod method() {
        return method;
    }

    /** The settings default, which cannot be unpaid; cash is the fallback. */
    public static PaymentChoice of(PaymentMode mode) {
        if (mode != null) {
            for (PaymentChoice choice : values()) {
                if (choice.method != null && choice.method.name().equals(mode.name())) {
                    return choice;
                }
            }
        }
        return CASH;
    }
}
