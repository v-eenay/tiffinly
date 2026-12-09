package com.progyan.tiffinly.orders;

import java.util.List;

/**
 * Order creation and the checked status machine.
 *
 * <p>Creation needs an open cash session and uses that session's business date.
 * Tokens come from {@code tokens} inside the same write transaction; item names and
 * prices are copied from the menu at that moment. A chosen payment is written in that
 * same transaction, so a save never leaves a paid-in-the-UI order that is unpaid in
 * the database. Status changes use a guarded update against the expected current state
 * and always append history.
 */
public interface OrderService {

    /**
     * Creates the order, its lines, the initial history row and any chosen payment in
     * one transaction.
     */
    Order createOrder(OrderCommand command);

    /** @throws OrderException with {@code NOT_FOUND} for an unknown order */
    Order order(String orderId);

    /** Orders still {@code PENDING}, {@code PREPARING} or {@code READY}, newest first. */
    List<Order> activeOrders();

    /** Status history, oldest first. */
    List<OrderStatusHistory> history(String orderId);

    /**
     * Moves the order when the move is allowed and the order still has the expected
     * state.
     *
     * @param unpaidCompletionConfirmed explicit operator confirmation for completing
     *        an {@code UNPAID} order; it is audited
     */
    Order changeStatus(String orderId, OrderStatus expectedStatus, OrderStatus nextStatus,
                       String reason, boolean unpaidCompletionConfirmed);
}
