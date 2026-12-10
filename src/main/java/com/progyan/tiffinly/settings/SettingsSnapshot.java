package com.progyan.tiffinly.settings;

import java.time.LocalTime;

/**
 * The branch settings the Settings screen edits, with code-supplied defaults for
 * keys missing from the {@code settings} table.
 *
 * <p>Device configuration and hardware addresses are deliberately absent; they are
 * not editable until their features exist. Language is stored and applied
 * separately because it takes effect immediately rather than on save.
 */
public record SettingsSnapshot(
        String businessName,
        LocalTime businessDayCutoff,
        ReceiptMode receiptMode,
        String receiptFooter,
        PaymentMode defaultPaymentMode,
        boolean printAuto,
        boolean announceAuto,
        int displayMaxTokens,
        int displayScreenIndex,
        String backupDir,
        int backupKeep) {
}
