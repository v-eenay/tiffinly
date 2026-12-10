package com.progyan.tiffinly.cash;

import java.util.Optional;

/**
 * Cash sessions: at most one open per branch, a nonnegative opening float, and a
 * close that records counted cash, expected cash and their difference.
 *
 * <p>Expected cash is {@code opening float + cash payments - cash refunds} for this
 * session only; digital methods never enter it. A session keeps the business date it
 * opened on, even when it closes after the cutoff. Closed sessions are immutable.
 */
public interface CashService {

    /** The branch's open session, if there is one. */
    Optional<CashSession> currentSession();

    /**
     * The name of the seeded operator, for the POS context line. MVP has no login,
     * so this is the actor every audit row already records.
     */
    String operatorName();

    /** @return the opened session; rejects a negative float or an already open session */
    CashSession open(long openingFloatPaisa);

    /** The calculation and warnings to show before closing. */
    ClosePreview previewClose(String sessionId);

    /** Closes the session, recalculating expected cash inside the transaction. */
    CashSession close(String sessionId, long countedCashPaisa, String note);
}
