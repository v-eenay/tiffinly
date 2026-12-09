package com.progyan.tiffinly.orders;

import java.util.List;

/**
 * Input for a new order: the cart lines and an optional note.
 */
public record OrderCommand(List<OrderLineRequest> items, String note) {

    public OrderCommand {
        items = items == null ? List.of() : List.copyOf(items);
        note = note == null || note.isBlank() ? null : note.trim();
    }
}
