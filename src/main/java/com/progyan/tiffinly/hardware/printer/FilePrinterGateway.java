package com.progyan.tiffinly.hardware.printer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Development and test printer: writes the ESC/POS bytes to a file in the spool
 * folder. It proves the formatter, encoder and queue without a device, and it never
 * pretends a real printer exists.
 */
public final class FilePrinterGateway implements PrinterGateway {

    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private final Path spoolDir;
    private final Clock clock;
    private final EscPosEncoder encoder = new EscPosEncoder();
    private final AtomicLong sequence = new AtomicLong();

    public FilePrinterGateway(Path spoolDir, Clock clock) {
        this.spoolDir = spoolDir;
        this.clock = clock;
    }

    @Override
    public void print(ReceiptDocument document) throws PrinterException {
        try {
            Files.createDirectories(spoolDir);
            String name = "receipt-" + OffsetDateTime.now(clock).format(STAMP)
                    + "-" + sequence.incrementAndGet() + ".escpos";
            Files.write(spoolDir.resolve(name), encoder.encode(document));
        } catch (IOException failure) {
            throw new PrinterException("could not write to the print spool", failure);
        }
    }

    @Override
    public PrinterStatus status() {
        // The spool folder is made on the first job, so an absent folder is fine when
        // its parent can take it.
        if (Files.isDirectory(spoolDir)) {
            return Files.isWritable(spoolDir)
                    ? PrinterStatus.ready()
                    : PrinterStatus.unavailable("the spool folder is not writable");
        }
        Path parent = spoolDir.toAbsolutePath().getParent();
        return parent != null && Files.isDirectory(parent) && Files.isWritable(parent)
                ? PrinterStatus.ready()
                : PrinterStatus.unavailable("the spool folder cannot be made");
    }

    public Path spoolDir() {
        return spoolDir;
    }
}
