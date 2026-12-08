package com.progyan.tiffinly.common;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

/** The cutoff rule: strictly before the cutoff belongs to the previous date. */
class BusinessDayTest {

    @Test
    void aTimeBeforeTheCutoffBelongsToThePreviousDate() {
        LocalTime cutoff = LocalTime.of(4, 0);

        assertEquals(LocalDate.of(2026, 12, 8),
                BusinessDay.dateFor(LocalDateTime.of(2026, 12, 9, 3, 59), cutoff));
        assertEquals(LocalDate.of(2026, 12, 9),
                BusinessDay.dateFor(LocalDateTime.of(2026, 12, 9, 4, 0), cutoff));
    }

    @Test
    void theMidnightDefaultKeepsTheCalendarDate() {
        assertEquals(LocalDate.of(2026, 12, 9),
                BusinessDay.dateFor(LocalDateTime.of(2026, 12, 9, 0, 0), LocalTime.MIDNIGHT));
        assertEquals(LocalDate.of(2026, 12, 9),
                BusinessDay.dateFor(LocalDateTime.of(2026, 12, 9, 23, 59), LocalTime.MIDNIGHT));
    }
}
