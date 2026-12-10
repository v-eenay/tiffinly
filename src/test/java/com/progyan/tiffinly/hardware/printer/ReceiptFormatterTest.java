package com.progyan.tiffinly.hardware.printer;

import static org.assertj.core.api.Assertions.assertThat;

import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderLine;
import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.PaymentStatus;
import com.progyan.tiffinly.settings.ReceiptMode;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Receipt content without a printer: detailed, token only and the test page. */
class ReceiptFormatterTest {

    private final ReceiptFormatter formatter = new ReceiptFormatter();

    private static final Order ORDER = new Order(
            "o1",
            LocalDate.of(2026, 12, 9),
            7,
            "ORD-20261209-00007",
            OrderStatus.PENDING,
            PaymentStatus.PAID,
            19000,
            null,
            "s1",
            "2026-12-09T12:30:00+05:45",
            "2026-12-09T12:30:00+05:45",
            null,
            null,
            null,
            List.of(
                    new OrderLine("l1", "i1", "Veg Momo", 8000, 2, 16000),
                    new OrderLine("l2", "i2", "Tea", 3000, 1, 3000)));

    @Test
    void aDetailedReceiptHasTheHeaderTokenItemsTotalAndPayment() {
        ReceiptDocument document = formatter.format(
                ORDER, ReceiptMode.DETAILED, "  Canteen Two  ", "Thank you");

        assertThat(document.text())
                .contains("Canteen Two")
                .contains("TOKEN")
                .contains("7")
                .contains("ORD-20261209-00007")
                .contains("09 Dec 2026 12:30")
                .contains("2 x Veg Momo")
                .contains("Rs 160.00")
                .contains("1 x Tea")
                .contains("Rs 30.00")
                .contains("TOTAL  Rs 190.00")
                .contains("PAYMENT  PAID")
                .contains("Thank you");
        assertThat(document.lines()).anySatisfy(line -> {
            assertThat(line.text()).isEqualTo("7");
            assertThat(line.size()).isEqualTo(ReceiptLine.Size.DOUBLE);
            assertThat(line.align()).isEqualTo(ReceiptLine.Align.CENTER);
        });
    }

    @Test
    void tokenOnlyIsJustTheNameAndTheTokenBlock() {
        ReceiptDocument document = formatter.format(
                ORDER, ReceiptMode.TOKEN_ONLY, "Canteen Two", "Thank you");

        assertThat(document.text())
                .contains("Canteen Two")
                .contains("TOKEN")
                .contains("7")
                .doesNotContain("Veg Momo")
                .doesNotContain("TOTAL")
                .doesNotContain("Thank you");
    }

    @Test
    void anEmptyFooterAddsNoBlankTailAndTheTestPageNeedsNoOrder() {
        ReceiptDocument detailed = formatter.format(ORDER, ReceiptMode.DETAILED, "", "   ");
        assertThat(detailed.text()).doesNotContain("\n\n\n");

        ReceiptDocument test = formatter.testPage("Tiffinly Canteen", "Thank you");
        assertThat(test.text())
                .contains("Tiffinly Canteen")
                .contains("TEST PRINT")
                .contains("Thank you");
    }
}
