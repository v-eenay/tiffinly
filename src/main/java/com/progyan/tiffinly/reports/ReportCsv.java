package com.progyan.tiffinly.reports;

import java.util.Locale;

/**
 * A sectioned CSV of one report: summary, orders by status, payments, items,
 * cancelled orders and refunds. Amounts stay in integer paisa.
 *
 * <p>RFC 4180 quoting is used for commas, quotes and line breaks. A value that starts
 * with {@code =}, {@code +} or {@code @} gets a leading apostrophe, so a spreadsheet
 * shows the text and runs no formula; negative numbers keep their sign.
 */
public final class ReportCsv {

    private ReportCsv() {
    }

    public static String write(SalesReport report) {
        StringBuilder csv = new StringBuilder();

        csv.append("summary\n");
        row(csv, "from", report.from().toString());
        row(csv, "to", report.to().toString());
        row(csv, "gross_paisa", Long.toString(report.grossPaisa()));
        row(csv, "refunds_paisa", Long.toString(report.refundsPaisa()));
        row(csv, "net_paisa", Long.toString(report.netPaisa()));
        csv.append('\n');

        csv.append("orders_by_status\n");
        row(csv, "status", "orders");
        for (SalesReport.StatusCount count : report.statusCounts()) {
            row(csv, count.status().name(), Integer.toString(count.orders()));
        }
        csv.append('\n');

        csv.append("payments\n");
        row(csv, "method", "payments", "gross_paisa", "refunds_paisa", "net_paisa");
        for (SalesReport.MethodTotal method : report.methods()) {
            row(csv, method.method().name(), Integer.toString(method.payments()),
                    Long.toString(method.grossPaisa()),
                    Long.toString(method.refundsPaisa()),
                    Long.toString(method.netPaisa()));
        }
        csv.append('\n');

        csv.append("items\n");
        row(csv, "item", "quantity", "total_paisa");
        for (SalesReport.ItemTotal item : report.items()) {
            row(csv, item.name(), Long.toString(item.quantity()),
                    Long.toString(item.totalPaisa()));
        }
        csv.append('\n');

        csv.append("cancelled_orders\n");
        row(csv, "token", "order_no", "business_date", "total_paisa", "payment_status",
                "reason");
        for (SalesReport.CancelledOrder order : report.cancelledOrders()) {
            row(csv, Integer.toString(order.tokenNo()), order.orderNo(),
                    order.businessDate().toString(), Long.toString(order.totalPaisa()),
                    order.paymentStatus().name(), order.reason());
        }
        csv.append('\n');

        csv.append("refunds\n");
        row(csv, "order_no", "method", "amount_paisa", "reason");
        for (SalesReport.RefundLine refund : report.refundLines()) {
            row(csv, refund.orderNo(), refund.method().name(),
                    Long.toString(refund.amountPaisa()), refund.reason());
        }
        return csv.toString();
    }

    private static void row(StringBuilder csv, String... values) {
        for (int index = 0; index < values.length; index++) {
            if (index > 0) {
                csv.append(',');
            }
            csv.append(escape(values[index]));
        }
        csv.append('\n');
    }

    static String escape(String value) {
        String text = value == null ? "" : value;
        if (!text.isEmpty() && "=+@".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        if (text.contains(",") || text.contains("\"") || text.contains("\n")
                || text.contains("\r")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }

    /** File name for a range, for example {@code tiffinly-report-2026-12-08_2026-12-08.csv}. */
    public static String fileName(SalesReport report) {
        return String.format(Locale.ROOT, "tiffinly-report-%s_%s.csv",
                report.from(), report.to());
    }
}
