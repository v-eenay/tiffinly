package com.progyan.tiffinly.hardware.printer;

/** Whether a printer can be reached now, with a short reason when it cannot. */
public record PrinterStatus(boolean available, String detail) {

    public static PrinterStatus ready() {
        return new PrinterStatus(true, "");
    }

    public static PrinterStatus unavailable(String detail) {
        return new PrinterStatus(false, detail);
    }
}
