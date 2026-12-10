package com.progyan.tiffinly.reports;

import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.PaymentStatus;
import com.progyan.tiffinly.payments.PaymentMethod;
import java.time.LocalDate;
import java.util.List;

/**
 * One branch's read-only sales report for a business-date range.
 *
 * <p>Money figures are a payment ledger, not order totals: {@code grossPaisa} sums
 * payments and {@code refundsPaisa} sums refunds recorded in the range, so an order
 * paid today and refunded tomorrow counts in two days. Item totals come from
 * non-cancelled orders. All amounts stay in integer paisa.
 *
 * <p>Every list is complete for the range: all four payment methods and all five
 * statuses appear with zero when they have no rows, so a table never changes shape
 * between ranges.
 */
public record SalesReport(
        LocalDate from,
        LocalDate to,
        long grossPaisa,
        long refundsPaisa,
        long netPaisa,
        List<StatusCount> statusCounts,
        List<MethodTotal> methods,
        List<ItemTotal> items,
        List<CancelledOrder> cancelledOrders,
        List<RefundLine> refundLines) {

    public SalesReport {
        statusCounts = List.copyOf(statusCounts);
        methods = List.copyOf(methods);
        items = List.copyOf(items);
        cancelledOrders = List.copyOf(cancelledOrders);
        refundLines = List.copyOf(refundLines);
    }

    /** Orders of every status in the range, cancelled included. */
    public int orderCount() {
        return statusCounts.stream().mapToInt(StatusCount::orders).sum();
    }

    /** Units sold across the non-cancelled order lines. */
    public long itemCount() {
        return items.stream().mapToLong(ItemTotal::quantity).sum();
    }

    /** True when the range has no order and no money row. */
    public boolean empty() {
        return orderCount() == 0 && grossPaisa == 0 && refundsPaisa == 0;
    }

    public record StatusCount(OrderStatus status, int orders) {
    }

    /** Payments and refunds for one method, with their net. */
    public record MethodTotal(
            PaymentMethod method, int payments, long grossPaisa, long refundsPaisa) {

        public long netPaisa() {
            return grossPaisa - refundsPaisa;
        }
    }

    public record ItemTotal(String name, long quantity, long totalPaisa) {
    }

    public record CancelledOrder(
            int tokenNo,
            String orderNo,
            LocalDate businessDate,
            long totalPaisa,
            PaymentStatus paymentStatus,
            String reason) {
    }

    public record RefundLine(
            String orderNo, PaymentMethod method, long amountPaisa, String reason) {
    }
}
