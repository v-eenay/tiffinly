package com.progyan.tiffinly.hardware.printer;

/** The checked life of a print job: pending, claimed by the worker, then done or failed. */
public enum PrintJobStatus {

    PENDING,
    PRINTING,
    DONE,
    FAILED
}
