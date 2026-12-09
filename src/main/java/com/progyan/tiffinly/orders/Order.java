package com.progyan.tiffinly.orders;

import java.time.LocalDate;
import java.util.List;

/**
 * A saved order with its item snapshots.
 *
 * <p>The business date is fixed at creation. {@code tokenNo} is the integer daily
 * token; {@code orderNo} is the display label {@code ORD-YYYYMMDD-NNNNN}. The id is
 * the identity.
 */
public record Order(
        String id,
        LocalDate businessDate,
        int tokenNo,
        String orderNo,
        OrderStatus status,
        PaymentStatus paymentStatus,
        long totalPaisa,
        String note,
        String cashSessionId,
        String createdAt,
        String updatedAt,
        String readyAt,
        String completedAt,
        String cancelReason,
        List<OrderLine> lines) {

    public Order {
        lines = List.copyOf(lines);
    }
}
