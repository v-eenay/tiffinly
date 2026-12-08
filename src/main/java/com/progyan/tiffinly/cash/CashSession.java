package com.progyan.tiffinly.cash;

import java.time.LocalDate;

/**
 * One cash session as the service returns it.
 *
 * <p>A session is open while {@code closedAt} is null. The close fields are
 * present only on a closed session, and a closed session is immutable.
 */
public record CashSession(
        String id,
        LocalDate businessDate,
        String openedAt,
        String openedBy,
        long openingFloatPaisa,
        String closedAt,
        String closedBy,
        Long expectedCashPaisa,
        Long countedCashPaisa,
        Long differencePaisa,
        String note) {

    public boolean open() {
        return closedAt == null;
    }
}
