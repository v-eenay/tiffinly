package com.progyan.tiffinly.reports;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.PaymentStatus;
import com.progyan.tiffinly.payments.PaymentMethod;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A deterministic report for screens that only need rows on show: the working fixture
 * from {@code wiki/reports.md} (gross 35,000, refunds 5,000, net 30,000 paisa).
 */
public final class ReportFixtures {

    private ReportFixtures() {
    }

    /** A report service that answers every range with {@link #sample}. */
    public static ReportService service() {
        ReportService service = mock(ReportService.class);
        when(service.report(any(), any())).thenAnswer(invocation ->
                sample(invocation.getArgument(0), invocation.getArgument(1)));
        return service;
    }

    /** A report service that answers every range with an empty report. */
    public static ReportService emptyService() {
        ReportService service = mock(ReportService.class);
        when(service.report(any(), any())).thenAnswer(invocation ->
                empty(invocation.getArgument(0), invocation.getArgument(1)));
        return service;
    }

    public static SalesReport sample(LocalDate from, LocalDate to) {
        List<SalesReport.StatusCount> statuses = new ArrayList<>();
        for (OrderStatus status : OrderStatus.values()) {
            int orders = switch (status) {
                case PENDING -> 1;
                case PREPARING -> 0;
                case READY -> 2;
                case COMPLETED -> 3;
                case CANCELLED -> 1;
            };
            statuses.add(new SalesReport.StatusCount(status, orders));
        }
        return new SalesReport(
                from,
                to,
                35000,
                5000,
                30000,
                statuses,
                List.of(
                        new SalesReport.MethodTotal(PaymentMethod.CASH, 2, 20000, 0),
                        new SalesReport.MethodTotal(PaymentMethod.FONEPAY, 0, 0, 0),
                        new SalesReport.MethodTotal(PaymentMethod.ESEWA, 1, 0, 5000),
                        new SalesReport.MethodTotal(PaymentMethod.KHALTI, 1, 15000, 0)),
                List.of(
                        new SalesReport.ItemTotal("Veg Momo", 4, 32000),
                        new SalesReport.ItemTotal("Masala Tea", 2, 6000),
                        new SalesReport.ItemTotal("Buff, Momo", 1, 15000)),
                List.of(new SalesReport.CancelledOrder(7, "ORD-20261208-00007",
                        from, 3000, PaymentStatus.PAID, "Customer left")),
                List.of(new SalesReport.RefundLine("ORD-20261208-00001",
                        PaymentMethod.ESEWA, 5000, "Wrong item")));
    }

    public static SalesReport empty(LocalDate from, LocalDate to) {
        List<SalesReport.StatusCount> statuses = new ArrayList<>();
        for (OrderStatus status : OrderStatus.values()) {
            statuses.add(new SalesReport.StatusCount(status, 0));
        }
        List<SalesReport.MethodTotal> methods = new ArrayList<>();
        for (PaymentMethod method : PaymentMethod.values()) {
            methods.add(new SalesReport.MethodTotal(method, 0, 0, 0));
        }
        return new SalesReport(from, to, 0, 0, 0, statuses, methods,
                List.of(), List.of(), List.of());
    }
}
