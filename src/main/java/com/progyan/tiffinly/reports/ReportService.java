package com.progyan.tiffinly.reports;

import java.time.LocalDate;

/**
 * Read-only reports. Every query is branch-scoped and bound by parameter.
 *
 * <p>The date range is a range of <em>business dates</em>, both ends included.
 * Payments and refunds use the business date of the cash session that recorded
 * them; orders and item sales use the order's business date. A refund in a later
 * session therefore belongs to the later day, never to the day of its payment.
 */
public interface ReportService {

    /**
     * @param from first business date, included
     * @param to last business date, included
     * @throws IllegalArgumentException when {@code from} is after {@code to}
     */
    SalesReport report(LocalDate from, LocalDate to);
}
