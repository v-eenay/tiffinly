package com.progyan.tiffinly.hardware.printer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderCommand;
import com.progyan.tiffinly.orders.OrderLineRequest;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.payments.PaymentMethod;
import com.progyan.tiffinly.settings.ReceiptMode;
import com.progyan.tiffinly.settings.SettingsService;
import com.progyan.tiffinly.settings.SettingsSnapshot;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * The durable print queue against a real database: the job is written with the
 * order, auto-print off writes none, a failed send keeps the order and ends FAILED,
 * a reprint adds a row, and a restart re-queues interrupted work.
 */
@SpringBootTest
class PrintQueueTest {

    private static final Path DATA_DIR = tempDirectory();

    @DynamicPropertySource
    static void dataDirectory(DynamicPropertyRegistry registry) {
        registry.add("tiffinly.data-dir", DATA_DIR::toString);
    }

    @Autowired
    OrderService orders;

    @Autowired
    CashService cash;

    @Autowired
    MenuService menu;

    @Autowired
    SettingsService settings;

    @Autowired
    PrintService printer;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    PrinterGateway gateway;

    private String momo;

    @BeforeEach
    void reset() {
        jdbc.update("DELETE FROM refunds");
        jdbc.update("DELETE FROM payments");
        jdbc.update("DELETE FROM print_jobs");
        jdbc.update("DELETE FROM order_status_history");
        jdbc.update("DELETE FROM order_items");
        jdbc.update("DELETE FROM orders");
        jdbc.update("DELETE FROM daily_tokens");
        jdbc.update("DELETE FROM cash_sessions");
        jdbc.update("DELETE FROM audit_logs");
        jdbc.update("DELETE FROM menu_items");
        jdbc.update("DELETE FROM categories");

        String snacks = menu.createCategory("Snacks");
        momo = menu.createItem(snacks, "Momo", 8000);
        cash.open(10000);
        printing(ReceiptMode.DETAILED, true);
    }

    @Test
    void theJobIsWrittenWithTheOrderAndFollowsTheReceiptSetting() {
        Order order = save(PaymentMethod.CASH);

        Map<String, Object> job = jobOf(order.id());
        assertThat(job.get("kind")).isEqualTo("RECEIPT");
        assertThat(job.get("status")).isEqualTo("PENDING");
        assertThat(job.get("attempts")).isEqualTo(0);
        assertThat(count("SELECT COUNT(*) FROM print_jobs")).isOne();

        printing(ReceiptMode.TOKEN_ONLY, true);
        Order second = save(PaymentMethod.CASH);
        assertThat(jobOf(second.id()).get("kind")).isEqualTo("TOKEN");

        printing(ReceiptMode.DETAILED, false);
        save(PaymentMethod.CASH);
        assertThat(count("SELECT COUNT(*) FROM print_jobs"))
                .as("auto-print off writes no job at all")
                .isEqualTo(2);
    }

    @Test
    void aFailedSendKeepsTheOrderAndEndsFailedAfterThreeAttempts() throws Exception {
        Order order = save(PaymentMethod.CASH);
        doThrow(new PrinterException("printer is offline")).when(gateway).print(any());

        assertThat(printer.processOneJob()).isTrue();
        assertThat(printer.processOneJob()).isTrue();
        assertThat(printer.processOneJob()).isTrue();

        Map<String, Object> job = jobOf(order.id());
        assertThat(job.get("status")).isEqualTo("FAILED");
        assertThat(job.get("attempts")).isEqualTo(3);
        assertThat((String) job.get("last_error")).contains("offline");
        assertThat(printer.hasFailures()).isTrue();
        assertThat(printer.failedOrderCount()).isOne();

        Order reread = orders.order(order.id());
        assertThat(reread.paymentStatus().name()).isEqualTo("PAID");
        assertThat(reread.totalPaisa()).isEqualTo(8000);
        assertThat(count("SELECT COUNT(*) FROM payments")).isOne();

        // A successful reprint is a new row; the failed one is left as it was.
        doNothing().when(gateway).print(any());
        PrintJob reprint = printer.reprint(order.id());
        assertThat(reprint.kind()).isEqualTo(PrintKind.REPRINT);
        assertThat(reprint.status()).isEqualTo(PrintJobStatus.PENDING);
        assertThat(printer.processOneJob()).isTrue();

        assertThat(jobOf(order.id()).get("status")).isEqualTo("FAILED");
        assertThat(jobOf(order.id()).get("attempts")).isEqualTo(3);
        assertThat(count("SELECT COUNT(*) FROM print_jobs WHERE status = 'DONE'")).isOne();
        assertThat(printer.hasFailures()).isFalse();
    }

    @Test
    void twoFailedJobsForOneOrderCountAsOneFailedOrder() throws Exception {
        Order order = save(PaymentMethod.CASH);
        doThrow(new PrinterException("printer is offline")).when(gateway).print(any());
        failThreeTimes();

        printer.reprint(order.id());
        failThreeTimes();

        assertThat(count("SELECT COUNT(*) FROM print_jobs WHERE status = 'FAILED'"))
                .as("the receipt and its reprint both failed")
                .isEqualTo(2);
        assertThat(printer.failedOrderCount())
                .as("one order needs attention, not two")
                .isOne();
        assertThat(printer.hasFailures()).isTrue();
    }

    @Test
    void restartRequeuesInterruptedJobsBeforePrintingThem() {
        Order order = save(PaymentMethod.CASH);
        jdbc.update("UPDATE print_jobs SET status = 'PRINTING', attempts = 1 WHERE order_id = ?",
                order.id());

        assertThat(printer.recoverInterrupted()).isOne();
        assertThat(jobOf(order.id()).get("status")).isEqualTo("PENDING");

        assertThat(printer.processOneJob()).isTrue();
        assertThat(jobOf(order.id()).get("status")).isEqualTo("DONE");
        assertThat(printer.hasFailures()).isFalse();
    }

    @Test
    void theWorkerThreadPrintsAQueuedJobAfterStart() throws Exception {
        Order order = save(PaymentMethod.CASH);

        printer.start();
        try {
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < deadline
                    && !"DONE".equals(jobOf(order.id()).get("status"))) {
                Thread.sleep(25);
            }
            assertThat(jobOf(order.id()).get("status")).isEqualTo("DONE");
            verify(gateway, timeout(2000)).print(any());
        } finally {
            printer.stop();
        }
    }

    @Test
    void testPrintUsesTheGatewayWithoutAJobOrAnOrder() throws Exception {
        printer.testPrint();
        verify(gateway).print(any());
        assertThat(count("SELECT COUNT(*) FROM print_jobs")).isZero();
        assertThat(count("SELECT COUNT(*) FROM orders")).isZero();
    }

    @Test
    void reprintOfAnUnknownOrderIsRejected() {
        assertThatThrownBy(() -> printer.reprint("missing"))
                .isInstanceOf(RuntimeException.class);
        assertThat(count("SELECT COUNT(*) FROM print_jobs")).isZero();
    }

    private Order save(PaymentMethod method) {
        return orders.createOrder(new OrderCommand(
                List.of(new OrderLineRequest(momo, 1)), null, method, null));
    }

    private void printing(ReceiptMode mode, boolean auto) {
        SettingsSnapshot current = settings.current();
        settings.save(new SettingsSnapshot(current.businessName(), current.businessDayCutoff(),
                mode, current.receiptFooter(), current.defaultPaymentMode(), auto,
                current.announceAuto(), current.displayMaxTokens(),
                current.displayScreenIndex(), current.backupDir(), current.backupKeep()));
    }

    /** The first job for the order; a reprint adds a later row. */
    private Map<String, Object> jobOf(String orderId) {
        return jdbc.queryForMap("SELECT kind, status, attempts, last_error"
                + " FROM print_jobs WHERE order_id = ? ORDER BY rowid LIMIT 1", orderId);
    }

    private void failThreeTimes() {
        assertThat(printer.processOneJob()).isTrue();
        assertThat(printer.processOneJob()).isTrue();
        assertThat(printer.processOneJob()).isTrue();
    }

    private int count(String sql) {
        Integer value = jdbc.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }

    private static Path tempDirectory() {
        try {
            return Files.createDirectories(
                    Path.of("target", "print-queue-test", UUID.randomUUID().toString()));
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
