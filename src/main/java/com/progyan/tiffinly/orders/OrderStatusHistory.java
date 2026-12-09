package com.progyan.tiffinly.orders;

/**
 * One immutable status change. The initial row has no previous status.
 */
public record OrderStatusHistory(
        String id,
        String orderId,
        OrderStatus fromStatus,
        OrderStatus toStatus,
        String reason,
        String changedBy,
        String changedAt) {
}
