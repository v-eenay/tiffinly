package com.progyan.tiffinly.ui.format;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MoneyTest {

    @Test
    void formatsPaisaAsRupees() {
        assertEquals("Rs 0.00", Money.npr(0, "Rs"));
        assertEquals("Rs 80.00", Money.npr(8000, "Rs"));
        assertEquals("Rs 12,345.67", Money.npr(1234567, "Rs"));
        assertEquals("Rs 0.05", Money.npr(5, "Rs"));
    }

    @Test
    void formatsPaisaInTheNepaliUnit() {
        assertEquals("रू 190.00", Money.npr(19000, "रू"));
        assertEquals("रू 12,345.67", Money.npr(1234567, "रू"));
    }
}
