package com.progyan.tiffinly.orders;

/**
 * A committed order status change, published inside the transaction.
 *
 * <p>Listeners use {@code @TransactionalEventListener} with {@code AFTER_COMMIT}, so a
 * rolled-back change never reaches the speaker or the customer board. The token and
 * order number travel with the event, so a listener needs no second read.
 */
public record OrderStatusChanged(
        String orderId,
        int tokenNo,
        String orderNo,
        OrderStatus from,
        OrderStatus to) {
}
