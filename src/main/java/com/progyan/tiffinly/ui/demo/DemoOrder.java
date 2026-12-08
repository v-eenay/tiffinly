package com.progyan.tiffinly.ui.demo;

import java.time.LocalDate;
import java.util.List;

/**
 * A demo order: what the POS would have committed if the orders feature existed.
 *
 * <p>It carries a token per business date, snapshot names and prices, a payment
 * mode and a preparation status, but lives only in the demo store.
 */
public record DemoOrder(
        String id,
        String sessionId,
        LocalDate businessDate,
        int token,
        String orderNo,
        DemoPayment payment,
        DemoStatus status,
        String createdAt,
        List<DemoLine> lines) {

    /** Display token: at least three digits, as the token rule requires. */
    public String tokenLabel() {
        return "%03d".formatted(token);
    }

    public long totalPaisa() {
        return lines.stream().mapToLong(DemoLine::lineTotalPaisa).sum();
    }

    public DemoOrder withStatus(DemoStatus next) {
        return new DemoOrder(id, sessionId, businessDate, token, orderNo, payment, next, createdAt, lines);
    }
}
