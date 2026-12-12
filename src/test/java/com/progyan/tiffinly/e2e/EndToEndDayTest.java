package com.progyan.tiffinly.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.progyan.tiffinly.TiffinlyApplication;
import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.cash.CashSession;
import com.progyan.tiffinly.cash.ClosePreview;
import com.progyan.tiffinly.common.config.AppSettings;
import com.progyan.tiffinly.hardware.audio.AnnouncementService;
import com.progyan.tiffinly.hardware.printer.PrintService;
import com.progyan.tiffinly.menu.MenuItem;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderCommand;
import com.progyan.tiffinly.orders.OrderLineRequest;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.PaymentStatus;
import com.progyan.tiffinly.payments.PaymentMethod;
import com.progyan.tiffinly.payments.PaymentService;
import com.progyan.tiffinly.reports.ReportService;
import com.progyan.tiffinly.reports.SalesReport;
import com.progyan.tiffinly.settings.SettingsService;
import com.progyan.tiffinly.settings.SettingsSnapshot;
import com.progyan.tiffinly.ui.OrderStatusUpdates;
import com.progyan.tiffinly.ui.board.CustomerBoardState;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.screen.KitchenView;
import com.progyan.tiffinly.ui.screen.OrdersView;
import com.progyan.tiffinly.ui.screen.ReportsView;
import com.progyan.tiffinly.ui.style.Fonts;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * One full canteen day on a throwaway database, then a restart.
 *
 * <p>Two cases share every assertion. With an operator database present, the day runs
 * on a copy of it, so the menu and settings are real. Without one, Flyway builds the
 * schema and seed rows from an empty file and the test makes its own menu. Set
 * {@code -Dtiffinly.e2e.source=<file>} to point at a different source, or at a missing
 * file to act as a machine with no operator database.
 *
 * <p>Each case makes a new folder under {@code target/e2e} and clears its transactional
 * rows, so the expected numbers never depend on what the source holds. A guard refuses
 * to start when the database in use is not that copy: once before any file is made and
 * again after Spring binds its settings. Each run deletes its own folder.
 */
class EndToEndDayTest {

    private static final Path WORK = Path.of("target", "e2e").toAbsolutePath().normalize();
    private static final Path SOURCE = source();

    private static ConfigurableApplicationContext context;
    private static PrintService printer;
    private static Scene scene;

    @BeforeAll
    static void start() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        try {
            Platform.startup(started::countDown);
        } catch (IllegalStateException alreadyRunning) {
            started.countDown();
        }
        assertTrue(started.await(15, TimeUnit.SECONDS), "JavaFX toolkit did not start");
        Platform.setImplicitExit(false);
        Fonts.load();
    }

    @AfterAll
    static void cleanUp() throws Exception {
        if (context != null) {
            context.close();
            context = null;
        }
        deleteTree(WORK);
    }

    /** Skipped only on a machine that has no operator database. */
    @Test
    void aFullDaySurvivesARestartOnACopyOfTheOperatorDatabase() throws Exception {
        assumeTrue(Files.isRegularFile(SOURCE),
                "no operator database at " + SOURCE + "; the empty-file case runs instead");
        runDay(true);
    }

    /** A clean install has no data: the migrations, the seed rows and the menu fallback. */
    @Test
    void aFullDaySurvivesARestartFromAnEmptyDatabase() throws Exception {
        runDay(false);
    }

    private static void runDay(boolean copySource) throws Exception {
        Path data = WORK.resolve("run-" + UUID.randomUUID());
        Path copy = data.resolve("tiffinly.db");
        requireCopyPath(data, copy);
        assertTrue(copy.startsWith(WORK), "the copy must live under target/e2e");
        assertFalse(copy.equals(SOURCE), "the copy must not be the operator database");
        Files.createDirectories(data);
        boolean fresh = !copySource;
        if (copySource) {
            Files.copy(SOURCE, copy, StandardCopyOption.REPLACE_EXISTING);
            copySidecar(data, "-wal");
            copySidecar(data, "-shm");
            System.out.println("E2E case: copy of " + SOURCE);
        } else {
            System.out.println("E2E case: empty database at " + copy);
        }
        try {
            runTheDay(data, copy, fresh);
        } finally {
            if (printer != null) {
                printer.stop();
                printer = null;
            }
            if (context != null) {
                context.close();
                context = null;
            }
            scene = null;
            deleteTree(data);
        }
    }

    private static void runTheDay(Path data, Path copy, boolean fresh) throws Exception {
        context = boot(data, copy);
        CashService cash = bean(CashService.class);
        MenuService menu = bean(MenuService.class);
        OrderService orders = bean(OrderService.class);
        PaymentService payments = bean(PaymentService.class);
        ReportService reports = bean(ReportService.class);
        SettingsService settings = bean(SettingsService.class);
        JdbcTemplate jdbc = bean(JdbcTemplate.class);
        printer = bean(PrintService.class);
        AnnouncementService audio = bean(AnnouncementService.class);
        CustomerBoardState board = bean(CustomerBoardState.class);
        OrderStatusUpdates updates = bean(OrderStatusUpdates.class);
        Strings strings = new Strings(Locale.ENGLISH);

        if (fresh) {
            // The empty file must hold the schema and the one seeded business, branch and user.
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM businesses", Integer.class),
                    "one seeded business");
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM branches", Integer.class),
                    "one seeded branch");
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class),
                    "one seeded user");
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM menu_items", Integer.class),
                    "a new database has no menu");
            assertEquals(2, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1", Integer.class),
                    "both migrations applied");
        }

        clearTransactionalRows(jdbc);
        String itemOne = firstAvailableItem(menu);
        String itemTwo = secondItem(menu, itemOne);
        if (fresh) {
            List<MenuItem> created = menu.items(false);
            assertEquals(2, created.size(), "the menu fallback makes two items");
            assertTrue(created.stream().allMatch(item -> item.available() && !item.archived()
                    && item.pricePaisa() > 0), "the fallback items can be sold");
        }
        turnOnAutoPrint(settings);
        assertTrue(!settings.current().businessName().isBlank(), "a business name exists");

        // 1. Open the session.
        CashSession session = cash.currentSession().orElseGet(() -> cash.open(10000));
        assertTrue(session.open(), "the session is open");

        // 2. Sell one paid order and one unpaid order.
        Order paid = orders.createOrder(new OrderCommand(
                List.of(new OrderLineRequest(itemOne, 1)), null, PaymentMethod.CASH, null));
        Order unpaid = orders.createOrder(new OrderCommand(
                List.of(new OrderLineRequest(itemTwo, 2)), null));
        assertEquals(PaymentStatus.PAID, paid.paymentStatus(), "the cash order is paid");
        assertEquals(PaymentStatus.UNPAID, unpaid.paymentStatus(), "the other order is unpaid");
        assertEquals(OrderStatus.PENDING, paid.status());
        assertEquals(OrderStatus.PENDING, unpaid.status());
        assertEquals(paid.tokenNo() + 1, unpaid.tokenNo(), "tokens are consecutive");
        assertEquals(1, paid.tokenNo(), "a new day starts at token 1");

        // 3. Orders shows both rows.
        OrdersView ordersView = new OrdersView(strings, orders, payments, printer, audio,
                PaymentMethod.CASH, () -> { });
        show(ordersView);
        await("Orders lists both orders", () -> table(ordersView).getItems().size() == 2);
        assertTrue(table(ordersView).getItems().stream()
                .anyMatch(order -> order.id().equals(paid.id())), "Orders shows the paid order");
        assertTrue(table(ordersView).getItems().stream()
                .anyMatch(order -> order.id().equals(unpaid.id())), "Orders shows the unpaid order");

        // 4. Kitchen works the paid order: waiting, preparing, ready.
        KitchenView kitchen = new KitchenView(strings, orders, updates);
        show(kitchen);
        await("Kitchen shows two cards", () -> kitchen.lookupAll(".kitchen-card").size() == 2);
        assertEquals("Pending", kitchenChip(kitchen, paid.tokenNo()),
                "the paid order waits in the kitchen");
        onFx(() -> kitchenButton(kitchen, paid.tokenNo(), "Start preparing").fire());
        await("the kitchen card moves to preparing",
                () -> "Preparing".equals(kitchenChip(kitchen, paid.tokenNo())));
        onFx(() -> kitchenButton(kitchen, paid.tokenNo(), "Ready").fire());
        await("the kitchen card moves to ready",
                () -> "Ready".equals(kitchenChip(kitchen, paid.tokenNo())));

        // 5. The operator returns to Orders and sees the ready state.
        show(ordersView);
        onFx(ordersView::onShown);
        await("Orders sees the ready order", () -> table(ordersView).getItems().stream()
                .anyMatch(order -> order.id().equals(paid.id())
                        && order.status() == OrderStatus.READY));

        // 6. Pay the unpaid order at the counter.
        payments.pay(unpaid.id(), PaymentMethod.CASH, null);
        assertEquals(PaymentStatus.PAID, orders.order(unpaid.id()).paymentStatus(),
                "the unpaid order is paid at the counter");
        onFx(ordersView::onShown);
        await("Orders shows the new payment", () -> table(ordersView).getItems().stream()
                .anyMatch(order -> order.id().equals(unpaid.id())
                        && order.paymentStatus() == PaymentStatus.PAID));

        // 7. Refund the first order in full.
        payments.refund(paid.id(), "customer changed mind");
        assertEquals(PaymentStatus.REFUNDED, orders.order(paid.id()).paymentStatus(),
                "the first order is refunded");
        assertEquals(1, payments.refunds(paid.id()).size(), "one refund row is stored");
        onFx(ordersView::onShown);
        await("Orders shows the refunded payment", () -> table(ordersView).getItems().stream()
                .anyMatch(order -> order.id().equals(paid.id())
                        && order.paymentStatus() == PaymentStatus.REFUNDED));

        // 8. Reprint the refunded order and let the print worker finish.
        printer.start();
        printer.reprint(paid.id());
        await("three receipts reach the spool", () -> spoolFiles(data) >= 3);
        await("no print failed", () -> !printer.hasFailures());
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM print_jobs", Integer.class),
                "two sale receipts and one reprint are stored");
        assertEquals(3, jdbc.queryForObject(
                "SELECT COUNT(*) FROM print_jobs WHERE status = 'DONE'", Integer.class),
                "every print job is done");

        // 9. Close the session on the expected cash.
        ClosePreview preview = cash.previewClose(session.id());
        long expectedCash = session.openingFloatPaisa()
                + paid.totalPaisa() + unpaid.totalPaisa() - paid.totalPaisa();
        assertEquals(expectedCash, preview.expectedCashPaisa(),
                "expected cash is opening + cash in - refund");
        assertEquals(2, preview.activeOrderCount(), "the close preview counts active orders");
        CashSession closed = cash.close(session.id(), expectedCash, "end-to-end day");
        assertTrue(!closed.open(), "the session is closed");
        assertEquals(0L, closed.differencePaisa(), "the counted cash matches");

        // 10. Reports for the day.
        SalesReport report = reports.report(session.businessDate(), session.businessDate());
        long gross = paid.totalPaisa() + unpaid.totalPaisa();
        assertEquals(gross, report.grossPaisa(), "gross payments");
        assertEquals(paid.totalPaisa(), report.refundsPaisa(), "refunds");
        assertEquals(gross - paid.totalPaisa(), report.netPaisa(), "net revenue");
        assertEquals(2, report.orderCount(), "two orders");
        assertEquals(3, report.itemCount(), "three items sold");
        assertEquals(1, report.refundLines().size(), "one refund line");
        assertEquals(2, report.methods().stream()
                .filter(method -> method.method() == PaymentMethod.CASH)
                .findFirst().orElseThrow().payments(), "two cash payments");
        assertEquals(0, report.cancelledOrders().size(), "no cancelled orders");
        ReportsView reportsView = new ReportsView(strings, reports, session::businessDate);
        show(reportsView);
        await("Reports draws its figures", () -> !hasVisibleError(reportsView)
                && reportsView.lookupAll(".kpi-value").size() >= 4);

        // 11. Restart on the same files.
        printer.stop();
        context.close();
        context = boot(data, copy);
        CashService cashAfter = bean(CashService.class);
        OrderService ordersAfter = bean(OrderService.class);
        PaymentService paymentsAfter = bean(PaymentService.class);
        ReportService reportsAfter = bean(ReportService.class);
        CustomerBoardState boardAfter = bean(CustomerBoardState.class);
        OrderStatusUpdates updatesAfter = bean(OrderStatusUpdates.class);

        assertTrue(cashAfter.currentSession().isEmpty(), "no session is open after the restart");
        Order paidAfter = ordersAfter.order(paid.id());
        Order unpaidAfter = ordersAfter.order(unpaid.id());
        assertEquals(OrderStatus.READY, paidAfter.status(), "the ready order survived");
        assertEquals(PaymentStatus.REFUNDED, paidAfter.paymentStatus(), "the refund survived");
        assertEquals(PaymentStatus.PAID, unpaidAfter.paymentStatus(), "the payment survived");
        assertEquals(1, paymentsAfter.refunds(paid.id()).size(), "one refund row survived");
        List<Order> active = ordersAfter.activeOrders();
        assertEquals(2, active.size(), "both orders are still active after the restart");
        SalesReport afterRestart = reportsAfter.report(
                session.businessDate(), session.businessDate());
        assertEquals(report.grossPaisa(), afterRestart.grossPaisa());
        assertEquals(report.refundsPaisa(), afterRestart.refundsPaisa());
        assertEquals(report.netPaisa(), afterRestart.netPaisa());
        assertEquals(report.orderCount(), afterRestart.orderCount());
        assertEquals(0, cashAfter.currentSession().stream()
                .filter(CashSession::open).count(), "the closed session stays closed");

        assertTrue(boardAfter.seed(boardAfter.revision(), active), "the board seeds");
        assertEquals(1, boardAfter.count(OrderStatus.READY), "the board shows the ready token");
        assertEquals(1, boardAfter.count(OrderStatus.PENDING), "the board shows the waiting token");

        KitchenView kitchenAfter = new KitchenView(
                new Strings(Locale.ENGLISH), ordersAfter, updatesAfter);
        show(kitchenAfter);
        await("Kitchen rebuilds both cards",
                () -> kitchenAfter.lookupAll(".kitchen-card").size() == 2);
        assertEquals("Ready", kitchenChip(kitchenAfter, paid.tokenNo()),
                "the ready card is back after the restart");

        OrdersView ordersRebuilt = new OrdersView(new Strings(Locale.ENGLISH), ordersAfter,
                paymentsAfter, bean(PrintService.class), bean(AnnouncementService.class),
                PaymentMethod.CASH, () -> { });
        show(ordersRebuilt);
        await("Orders rebuilds after the restart",
                () -> table(ordersRebuilt).getItems().size() == 2);
        System.out.println("E2E case passed (" + (fresh ? "empty file" : "operator copy") + ")");
    }

    private static Path source() {
        String given = System.getProperty("tiffinly.e2e.source");
        if (given != null && !given.isBlank()) {
            return Path.of(given).toAbsolutePath().normalize();
        }
        return new AppSettings(null, "tiffinly.db", 0).databaseFile().toAbsolutePath().normalize();
    }

    private static void requireCopyPath(Path dataDir, Path copy) {
        Path expected = copy.toAbsolutePath().normalize();
        Path resolvedFromSettings = new AppSettings(dataDir.toString(), "tiffinly.db", 0)
                .databaseFile().toAbsolutePath().normalize();
        if (!resolvedFromSettings.equals(expected)) {
            throw new IllegalStateException("refusing to start: the app would use "
                    + resolvedFromSettings + " but the copy is " + expected);
        }
    }

    private static ConfigurableApplicationContext boot(Path data, Path copy) {
        ConfigurableApplicationContext booted = new SpringApplicationBuilder(
                TiffinlyApplication.class)
                .headless(false)
                .run("--tiffinly.data-dir=" + data, "--spring.main.web-application-type=none");
        Path used = booted.getBean(AppSettings.class).databaseFile()
                .toAbsolutePath().normalize();
        if (!used.equals(copy.toAbsolutePath().normalize())) {
            booted.close();
            throw new IllegalStateException("refusing to run: the database in use is "
                    + used + " but the copy is " + copy);
        }
        return booted;
    }

    private static <T> T bean(Class<T> type) {
        return context.getBean(type);
    }

    private static void copySidecar(Path data, String suffix) throws IOException {
        Path sidecar = SOURCE.resolveSibling(SOURCE.getFileName() + suffix);
        if (Files.isRegularFile(sidecar)) {
            Files.copy(sidecar, data.resolve("tiffinly.db" + suffix),
                    StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** The copy is disposable, so every stored day starts from an empty ledger. */
    private static void clearTransactionalRows(JdbcTemplate jdbc) {
        jdbc.update("DELETE FROM refunds");
        jdbc.update("DELETE FROM payments");
        jdbc.update("DELETE FROM print_jobs");
        jdbc.update("DELETE FROM order_status_history");
        jdbc.update("DELETE FROM order_items");
        jdbc.update("DELETE FROM orders");
        jdbc.update("DELETE FROM daily_tokens");
        jdbc.update("DELETE FROM cash_sessions");
        jdbc.update("DELETE FROM audit_logs");
    }

    private static String firstAvailableItem(MenuService menu) {
        List<MenuItem> items = menu.items(false).stream()
                .filter(item -> item.available() && !item.archived() && item.pricePaisa() > 0)
                .toList();
        if (!items.isEmpty()) {
            return items.get(0).id();
        }
        String category = menu.createCategory("End-to-end");
        return menu.createItem(category, "Momo", 15000);
    }

    private static String secondItem(MenuService menu, String first) {
        return menu.items(false).stream()
                .filter(item -> item.available() && !item.archived() && item.pricePaisa() > 0)
                .map(MenuItem::id)
                .filter(id -> !id.equals(first))
                .findFirst()
                .orElseGet(() -> {
                    String category = menu.items(false).get(0).categoryId();
                    return menu.createItem(category, "Tea", 12000);
                });
    }

    private static void turnOnAutoPrint(SettingsService settings) {
        SettingsSnapshot current = settings.current();
        if (current.printAuto()) {
            return;
        }
        settings.save(new SettingsSnapshot(current.businessName(), current.businessDayCutoff(),
                current.receiptMode(), current.receiptFooter(), current.defaultPaymentMode(),
                true, current.announceAuto(), current.displayMaxTokens(),
                current.displayScreenIndex(), current.backupDir(), current.backupKeep()));
    }

    private static int spoolFiles(Path data) {
        Path spool = data.resolve("spool");
        if (!Files.isDirectory(spool)) {
            return 0;
        }
        try (Stream<Path> files = Files.list(spool)) {
            return (int) files.count();
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static boolean hasVisibleError(Node root) {
        return root.lookupAll(".error-text").stream().anyMatch(Node::isVisible);
    }

    @SuppressWarnings("unchecked")
    private static TableView<Order> table(OrdersView view) {
        return (TableView<Order>) view.lookup(".table-view");
    }

    private static String kitchenChip(KitchenView view, int token) {
        for (Node card : view.lookupAll(".kitchen-card")) {
            Label tokenLabel = (Label) card.lookup(".kitchen-token");
            if (tokenLabel != null && "%03d".formatted(token).equals(tokenLabel.getText())) {
                Label chip = (Label) card.lookup(".status-chip");
                return chip == null ? null : chip.getText();
            }
        }
        return null;
    }

    private static Button kitchenButton(KitchenView view, int token, String text) {
        for (Node card : view.lookupAll(".kitchen-card")) {
            Label tokenLabel = (Label) card.lookup(".kitchen-token");
            if (tokenLabel != null && "%03d".formatted(token).equals(tokenLabel.getText())) {
                for (Node node : card.lookupAll(".button")) {
                    Button button = (Button) node;
                    if (text.equals(button.getText())) {
                        return button;
                    }
                }
            }
        }
        throw new IllegalStateException("no button " + text + " on token " + token);
    }

    private static void show(Node view) throws Exception {
        onFx(() -> {
            Parent parent = (Parent) view;
            if (scene != null && scene.getRoot() != parent) {
                scene.setRoot(new javafx.scene.layout.Pane());
            }
            scene = new Scene(parent, 1024, 700);
            scene.getStylesheets().add(
                    TiffinlyApplication.class.getResource("/ui/app.css").toExternalForm());
            parent.applyCss();
            parent.layout();
        });
    }

    private static void await(String what, BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < deadline) {
            boolean[] ready = new boolean[1];
            onFx(() -> {
                scene.getRoot().applyCss();
                scene.getRoot().layout();
                ready[0] = condition.getAsBoolean();
            });
            if (ready[0]) {
                return;
            }
            Thread.sleep(50);
        }
        fail("not ready within 20s: " + what);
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
        assertTrue(done.await(20, TimeUnit.SECONDS), "FX task did not finish");
        if (failure[0] != null) {
            throw new AssertionError(failure[0]);
        }
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.delete(path);
                } catch (IOException failure) {
                    throw new IllegalStateException(failure);
                }
            });
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
