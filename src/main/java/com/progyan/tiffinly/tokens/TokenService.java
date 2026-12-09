package com.progyan.tiffinly.tokens;

import java.time.LocalDate;

/**
 * Daily token allocation for one branch and business date.
 *
 * <p>The sequence starts at 1 for each date, increases by one and never goes back.
 * Allocation must run inside the caller's write transaction so a failed order also
 * rolls the number back.
 */
public interface TokenService {

    /**
     * Consumes the next number for the branch and date.
     *
     * @throws org.springframework.transaction.IllegalTransactionStateException when
     *         called without an active transaction
     */
    int nextToken(String branchId, LocalDate businessDate);
}
