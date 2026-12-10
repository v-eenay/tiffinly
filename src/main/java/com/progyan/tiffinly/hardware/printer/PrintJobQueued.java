package com.progyan.tiffinly.hardware.printer;

/**
 * Published after the order transaction commits. It only wakes the worker: the
 * persisted {@code print_jobs} row is the recovery source, never this event.
 */
public record PrintJobQueued() {
}
