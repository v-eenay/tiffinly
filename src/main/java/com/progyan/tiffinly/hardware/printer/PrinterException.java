package com.progyan.tiffinly.hardware.printer;

/** A printer that is missing, unplugged, out of paper or otherwise not writable. */
public class PrinterException extends Exception {

    public PrinterException(String message) {
        super(message);
    }

    public PrinterException(String message, Throwable cause) {
        super(message, cause);
    }
}
