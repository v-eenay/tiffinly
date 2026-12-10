package com.progyan.tiffinly.hardware.printer;

import java.util.List;

/** A formatted receipt: lines only, with no device or ESC/POS detail. */
public record ReceiptDocument(List<ReceiptLine> lines) {

    public ReceiptDocument {
        lines = List.copyOf(lines);
    }

    /** The plain text of the document, one line per row; used by tests and the file printer. */
    public String text() {
        StringBuilder text = new StringBuilder();
        for (ReceiptLine line : lines) {
            text.append(line.text()).append('\n');
        }
        return text.toString();
    }
}
