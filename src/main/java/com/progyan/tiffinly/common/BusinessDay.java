package com.progyan.tiffinly.common;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * The business date rule: a local time strictly before the cutoff belongs to the
 * previous calendar date, otherwise to its own date.
 *
 * <p>Callers capture the result once and store it; it is never recalculated for a
 * row that already has it. The cutoff comes from settings (default midnight) once
 * the settings feature exists.
 */
public final class BusinessDay {

    private BusinessDay() {
    }

    public static LocalDate dateFor(LocalDateTime at, LocalTime cutoff) {
        return at.toLocalTime().isBefore(cutoff)
                ? at.toLocalDate().minusDays(1)
                : at.toLocalDate();
    }
}
