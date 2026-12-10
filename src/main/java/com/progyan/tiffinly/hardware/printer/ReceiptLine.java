package com.progyan.tiffinly.hardware.printer;

/**
 * One printed line, device independent. The encoder turns alignment, size and bold
 * into ESC/POS commands; the formatter never writes control bytes.
 */
public record ReceiptLine(String text, Align align, Size size, boolean bold) {

    public enum Align {
        LEFT,
        CENTER,
        RIGHT
    }

    public enum Size {
        NORMAL,
        DOUBLE
    }

    public static ReceiptLine left(String text) {
        return new ReceiptLine(text, Align.LEFT, Size.NORMAL, false);
    }

    public static ReceiptLine right(String text) {
        return new ReceiptLine(text, Align.RIGHT, Size.NORMAL, false);
    }

    public static ReceiptLine centered(String text) {
        return new ReceiptLine(text, Align.CENTER, Size.NORMAL, false);
    }

    public static ReceiptLine token(String text) {
        return new ReceiptLine(text, Align.CENTER, Size.DOUBLE, true);
    }
}
