package com.progyan.tiffinly.ui.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.progyan.tiffinly.ui.demo.DemoOrder;
import com.progyan.tiffinly.ui.demo.DemoPayment;
import com.progyan.tiffinly.ui.demo.DemoStatus;
import com.progyan.tiffinly.ui.demo.DemoStore;
import com.progyan.tiffinly.ui.i18n.Strings;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Reports on demo orders: today and preset ranges, the payment table, cancelled
 * orders excluded, and a CSV with faithful escaping.
 */
class ReportsViewTest {

    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-12-08T06:00:00Z"), ZoneId.of("Asia/Kathmandu"));

    @BeforeAll
    static void startToolkit() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        try {
            Platform.startup(started::countDown);
        } catch (IllegalStateException alreadyRunning) {
            started.countDown();
        }
        assertTrue(started.await(15, TimeUnit.SECONDS));
        Platform.setImplicitExit(false);
    }

    @Test
    void todayShowsTodaysNonCancelledOrders() throws Exception {
        ReportsView view = open(store());

        onFx(() -> {
            assertEquals(List.of("2", "3", "Rs 290.00", "1"), kpiValues(view));
            assertEquals(5, paymentTableRows(view), "every payment mode gets a row");
            assertEquals("Rs 240.00", paymentAmount(view, "Cash"));
            assertEquals("Rs 50.00", paymentAmount(view, "Unpaid"));
        });
    }

    @Test
    void presetsAndACustomRangeNarrowTheOrders() throws Exception {
        ReportsView view = open(store());

        onFx(() -> filter(view, 1).fire());
        onFx(() -> assertEquals("3", kpiValues(view).getFirst(), "last 7 days includes yesterday"));

        onFx(() -> filter(view, 2).fire());
        onFx(() -> assertEquals("3", kpiValues(view).getFirst(), "this month starts on the first"));

        onFx(() -> {
            filter(view, 3).fire();
            ((DatePicker) view.lookup(".date-picker")).setValue(LocalDate.of(2026, 11, 1));
            List<DatePicker> pickers = view.lookupAll(".date-picker").stream()
                    .map(DatePicker.class::cast)
                    .toList();
            pickers.get(1).setValue(LocalDate.of(2026, 11, 30));
        });

        onFx(() -> {
            assertEquals("1", kpiValues(view).getFirst(), "the custom range covers November");
            assertEquals("Rs 25.00", kpiValues(view).get(2));
        });
    }

    @Test
    void csvExcludesCancelledOrdersAndEscapesCommas() throws IOException {
        DemoStore demo = store();
        List<DemoOrder> orders = demo.orders().stream()
                .filter(order -> order.status() != DemoStatus.CANCELLED)
                .toList();

        String csv = ReportsView.csv(orders);
        List<String> lines = csv.lines().toList();

        assertEquals("order_no,token,business_date,status,payment,items,total_paisa", lines.getFirst());
        assertTrue(csv.contains("\"1 x Buff, Momo\""), "a comma in an item name is quoted");
        assertTrue(csv.contains("24000"));
        assertFalse(csv.contains("Samosa"), "cancelled orders are left out");
        assertEquals(5, lines.size(), "header plus four non-cancelled orders");
    }

    @Test
    void anEmptyRangeShowsZerosAndTheNextStep() throws Exception {
        Path dir = Files.createDirectories(
                Path.of("target", "reports-test", UUID.randomUUID().toString()));
        ReportsView view = open(new DemoStore(dir.resolve("demo-state.tsv"), CLOCK));

        onFx(() -> {
            assertEquals(List.of("0", "0", "Rs 0.00", "0"), kpiValues(view));
            assertTrue(view.lookupAll(".hint").stream()
                    .map(node -> ((Label) node).getText())
                    .anyMatch("No orders in this range yet. Save an order on the POS."::equals));
        });
    }

    // --- fixtures -------------------------------------------------------------

    private static DemoStore store() throws IOException {
        Path dir = Files.createDirectories(
                Path.of("target", "reports-test", UUID.randomUUID().toString()));
        Path file = dir.resolve("demo-state.tsv");
        StringBuilder state = new StringBuilder("# tiffinly demo state 1\n");
        order(state, "a", "2026-12-08", 1, DemoPayment.CASH, DemoStatus.READY, "Veg Momo", 12000, 2);
        order(state, "b", "2026-12-07", 2, DemoPayment.FONEPAY, DemoStatus.PENDING, "Buff, Momo", 16000, 1);
        order(state, "c", "2026-11-20", 3, DemoPayment.ESEWA, DemoStatus.COMPLETED, "Milk Tea", 2500, 1);
        order(state, "d", "2026-12-08", 4, DemoPayment.UNPAID, DemoStatus.PENDING, "Lassi", 5000, 1);
        order(state, "e", "2026-12-08", 5, DemoPayment.CASH, DemoStatus.CANCELLED, "Samosa", 3000, 1);
        Files.writeString(file, state.toString(), StandardCharsets.UTF_8);
        return new DemoStore(file, CLOCK);
    }

    private static void order(StringBuilder state, String id, String date, int token,
                              DemoPayment payment, DemoStatus status, String item,
                              long unitPaisa, int quantity) {
        state.append("order\t").append(id).append("\tsession-1\t").append(date).append('\t')
                .append(token).append("\tORD-").append(date.replace("-", ""))
                .append('-').append("%05d".formatted(token)).append('\t')
                .append(payment.name()).append('\t').append(status.name()).append('\t')
                .append(date).append("T10:00:00+05:45\n");
        state.append("line\t").append(id).append("\titem-").append(token).append('\t')
                .append(item).append('\t').append(unitPaisa).append('\t').append(quantity).append('\n');
    }

    private ReportsView open(DemoStore demo) throws Exception {
        ReportsView[] holder = new ReportsView[1];
        onFx(() -> {
            ReportsView view = new ReportsView(new Strings(Locale.ENGLISH), demo);
            Scene scene = new Scene(view, 1024, 700);
            scene.getStylesheets().add(
                    ReportsViewTest.class.getResource("/ui/app.css").toExternalForm());
            view.applyCss();
            view.layout();
            holder[0] = view;
        });
        return holder[0];
    }

    private static List<String> kpiValues(ReportsView view) {
        return view.lookupAll(".kpi-value").stream()
                .map(node -> ((Label) node).getText())
                .toList();
    }

    private static ToggleButton filter(ReportsView view, int index) {
        return (ToggleButton) view.lookupAll(".filter-button").toArray()[index];
    }

    private static int paymentTableRows(ReportsView view) {
        return ((javafx.scene.control.TableView<?>) view.lookup(".payment-table")).getItems().size();
    }

    private static String paymentAmount(ReportsView view, String method) {
        var table = (javafx.scene.control.TableView<?>) view.lookup(".payment-table");
        Object row = table.getItems().stream()
                .filter(item -> item.toString().contains(method) || item.toString().contains(method.toUpperCase()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no payment row for " + method));
        try {
            var methodField = row.getClass().getDeclaredMethod("payment");
            methodField.setAccessible(true);
            assertEquals(method.toUpperCase(), methodField.invoke(row).toString());
            var total = row.getClass().getDeclaredMethod("totalPaisa");
            total.setAccessible(true);
            return com.progyan.tiffinly.ui.format.Money.npr((Long) total.invoke(row), "Rs");
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static void onFx(ThrowingRunnable action) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        Throwable[] failure = new Throwable[1];
        Platform.runLater(() -> {
            try {
                action.run();
            } catch (Throwable throwable) {
                failure[0] = throwable;
            } finally {
                done.countDown();
            }
        });
        assertTrue(done.await(15, TimeUnit.SECONDS));
        if (failure[0] != null) {
            throw new AssertionError(failure[0]);
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
