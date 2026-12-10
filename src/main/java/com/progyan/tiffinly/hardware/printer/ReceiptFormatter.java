package com.progyan.tiffinly.hardware.printer;

import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderLine;
import com.progyan.tiffinly.orders.PaymentStatus;
import com.progyan.tiffinly.settings.ReceiptMode;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Turns a saved order into a device-independent receipt.
 *
 * <p>Content follows {@code wiki/hardware.md}: canteen name, a large centered token,
 * order number, date and time, item name with quantity and line total, the total,
 * the payment state, and the configurable footer. {@link ReceiptMode#TOKEN_ONLY}
 * prints only the name and the token block.
 *
 * <p>All text is English; the printer has no Devanagari code page.
 */
public final class ReceiptFormatter {

    /** Printable width of 80mm paper with the default font. */
    public static final int WIDTH = 48;

    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm", Locale.ENGLISH);

    public ReceiptDocument format(Order order, ReceiptMode mode, String businessName,
                                  String footer) {
        List<ReceiptLine> lines = new ArrayList<>();
        lines.add(ReceiptLine.centered(name(businessName)));
        lines.add(ReceiptLine.left(""));
        if (mode == ReceiptMode.TOKEN_ONLY) {
            lines.addAll(tokenBlock(order));
            return new ReceiptDocument(lines);
        }

        lines.addAll(tokenBlock(order));
        lines.add(ReceiptLine.left("Order  " + order.orderNo()));
        lines.add(ReceiptLine.left("Date   " + stamp(order.createdAt())));
        lines.add(ReceiptLine.left("-".repeat(WIDTH)));
        for (OrderLine line : order.lines()) {
            lines.add(ReceiptLine.left(item(line)));
            lines.add(ReceiptLine.right(money(line.lineTotalPaisa())));
        }
        lines.add(ReceiptLine.left("-".repeat(WIDTH)));
        lines.add(ReceiptLine.right("TOTAL  " + money(order.totalPaisa())));
        lines.add(ReceiptLine.right("PAYMENT  " + payment(order.paymentStatus())));
        String note = footer == null ? "" : footer.trim();
        if (!note.isEmpty()) {
            lines.add(ReceiptLine.left(""));
            for (String row : wrap(note)) {
                lines.add(ReceiptLine.centered(row));
            }
        }
        return new ReceiptDocument(lines);
    }

    /** A short page that proves a printer and paper path work. No order is involved. */
    public ReceiptDocument testPage(String businessName, String footer) {
        List<ReceiptLine> lines = new ArrayList<>();
        lines.add(ReceiptLine.centered(name(businessName)));
        lines.add(ReceiptLine.left(""));
        lines.add(ReceiptLine.token("TEST PRINT"));
        lines.add(ReceiptLine.left(""));
        lines.add(ReceiptLine.centered("The printer is connected."));
        String note = footer == null ? "" : footer.trim();
        if (!note.isEmpty()) {
            lines.add(ReceiptLine.left(""));
            lines.add(ReceiptLine.centered(note));
        }
        return new ReceiptDocument(lines);
    }

    private static List<ReceiptLine> tokenBlock(Order order) {
        List<ReceiptLine> lines = new ArrayList<>();
        lines.add(ReceiptLine.centered("TOKEN"));
        lines.add(ReceiptLine.token(Integer.toString(order.tokenNo())));
        lines.add(ReceiptLine.left(""));
        return lines;
    }

    private static String name(String businessName) {
        String name = businessName == null ? "" : businessName.trim();
        return name.isEmpty() ? "Tiffinly" : name;
    }

    private static String item(OrderLine line) {
        String prefix = line.quantity() + " x ";
        String name = line.itemName();
        int room = WIDTH - prefix.length() - money(line.lineTotalPaisa()).length() - 1;
        if (name.length() > room && room > 1) {
            name = name.substring(0, room - 1) + "~";
        }
        return prefix + name;
    }

    private static String stamp(String createdAt) {
        try {
            return OffsetDateTime.parse(createdAt).format(STAMP);
        } catch (RuntimeException invalid) {
            return createdAt;
        }
    }

    private static String payment(PaymentStatus status) {
        return status == null ? "" : switch (status) {
            case PAID -> "PAID";
            case UNPAID -> "UNPAID";
            case REFUNDED -> "REFUNDED";
        };
    }

    private static String money(long paisa) {
        return String.format(Locale.ROOT, "Rs %d.%02d", paisa / 100, Math.abs(paisa % 100));
    }

    private static List<String> wrap(String text) {
        List<String> rows = new ArrayList<>();
        String rest = text;
        while (rest.length() > WIDTH) {
            int cut = rest.lastIndexOf(' ', WIDTH);
            if (cut <= 0) {
                cut = WIDTH;
            }
            rows.add(rest.substring(0, cut));
            rest = rest.substring(cut).trim();
        }
        rows.add(rest);
        return rows;
    }
}
