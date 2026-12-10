package com.progyan.tiffinly.hardware.printer;

/** One persisted print job. {@code attempts} counts how many sends were started. */
public record PrintJob(
        String id,
        String orderId,
        PrintKind kind,
        PrintJobStatus status,
        int attempts,
        String lastError,
        String createdAt,
        String updatedAt) {
}
