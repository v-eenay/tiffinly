package com.progyan.tiffinly.orders;

import com.progyan.tiffinly.payments.PaymentMethod;
import java.util.List;

/**
 * Input for a new order: the cart lines, an optional note, and the payment chosen at
 * checkout. A {@code null} method saves the order unpaid.
 */
public record OrderCommand(List<OrderLineRequest> items, String note,
                           PaymentMethod paymentMethod, String paymentReference) {

    public OrderCommand(List<OrderLineRequest> items, String note) {
        this(items, note, null, null);
    }

    public OrderCommand {
        items = items == null ? List.of() : List.copyOf(items);
        note = note == null || note.isBlank() ? null : note.trim();
        paymentReference = paymentReference == null || paymentReference.isBlank()
                ? null
                : paymentReference.trim();
    }
}
