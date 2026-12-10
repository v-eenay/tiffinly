package com.progyan.tiffinly.hardware.printer;

/** Why a print job exists. A reprint is a new row and never changes the first job. */
public enum PrintKind {

    TOKEN,
    RECEIPT,
    REPRINT
}
