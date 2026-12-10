package com.progyan.tiffinly.hardware.printer;

/**
 * The only place bytes reach a printer.
 *
 * <p>A call blocks while the device accepts the document, so it runs on the printer
 * worker, never on the JavaFX thread and never inside a database transaction.
 */
public interface PrinterGateway {

    void print(ReceiptDocument document) throws PrinterException;

    PrinterStatus status();
}
