package com.progyan.tiffinly.ui.demo;

/** Payment selection recorded on a demo order; the label comes from the bundle. */
public enum DemoPayment {

    UNPAID("pay.unpaid"),
    CASH("pay.cash"),
    FONEPAY("pay.fonepay"),
    ESEWA("pay.esewa"),
    KHALTI("pay.khalti");

    private final String labelKey;

    DemoPayment(String labelKey) {
        this.labelKey = labelKey;
    }

    public String labelKey() {
        return labelKey;
    }
}
