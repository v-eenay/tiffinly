package com.progyan.tiffinly.cash;

/**
 * What the close dialog needs before the operator commits: the expected cash and the
 * warnings. The close itself recalculates inside its transaction.
 */
public record ClosePreview(
        String sessionId,
        long expectedCashPaisa,
        int activeOrderCount,
        boolean businessDateRolledOver) {
}
