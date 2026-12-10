package com.progyan.tiffinly.ui.style;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.menu.Category;
import com.progyan.tiffinly.menu.MenuItem;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.hardware.audio.AnnouncementService;
import com.progyan.tiffinly.hardware.printer.PrintService;
import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderLine;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.PaymentStatus;
import com.progyan.tiffinly.payments.PaymentService;
import com.progyan.tiffinly.settings.PaymentMode;
import com.progyan.tiffinly.settings.ReceiptMode;
import com.progyan.tiffinly.settings.SettingsService;
import com.progyan.tiffinly.settings.SettingsSnapshot;
import com.progyan.tiffinly.ui.demo.DemoOrder;
import com.progyan.tiffinly.ui.demo.DemoPayment;
import com.progyan.tiffinly.ui.demo.DemoStatus;
import com.progyan.tiffinly.ui.board.ReadyBoardState;
import com.progyan.tiffinly.ui.demo.DemoStore;
import com.progyan.tiffinly.ui.i18n.Strings;
import com.progyan.tiffinly.ui.motion.Motion;
import com.progyan.tiffinly.ui.shell.Shell;
import com.progyan.tiffinly.ui.shell.ViewId;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The four visual baselines from the premium plan: every screen at 900x600,
 * 1024x700, 1366x768 and 1920x1080, in English and Nepali.
 *
 * <p>Each screen is compared pixel by pixel with a stored PNG. A small tolerance
 * absorbs text anti-aliasing, but a moved card, a clipped label or a new control
 * changes far more pixels than the limit. A deliberate design change is accepted
 * with {@code -Dtiffinly.baseline.update=true}; the test then rewrites every PNG.
 *
 * <p>The stored images were made on Windows at 100% scaling. Run the update flag
 * once on another platform, then commit the new images with the change.
 */
class VisualBaselineTest {

    private static final List<Size> SIZES = List.of(
            new Size(900, 600),
            new Size(1024, 700),
            new Size(1366, 768),
            new Size(1920, 1080));
    private static final List<Locale> LOCALES =
            List.of(Locale.ENGLISH, Locale.of("ne"));

    /** A channel difference under this value is anti-aliasing, not a layout change. */
    private static final int CHANNEL_TOLERANCE = 8;

    /** At most this share of pixels may differ, e.g. 0.2% = 5184 pixels at 900x600. */
    private static final double PIXEL_SHARE_TOLERANCE = 0.002;

    private static final Path BASELINE = Path.of("src", "test", "resources", "ui", "baseline");
    private static final Path ACTUAL = Path.of("target", "visual-baseline");
    private static final boolean UPDATE = Boolean.getBoolean("tiffinly.baseline.update");

    private static final Category SNACKS = new Category("c1", "Snacks", 0, true, false);
    private static final MenuItem MOMO =
            new MenuItem("i1", "c1", "Veg Momo", 8000, 0, true, false);
    private static final MenuItem TEA =
            new MenuItem("i2", "c1", "Masala Tea", 3000, 1, true, false);
    private static final SettingsSnapshot SETTINGS = new SettingsSnapshot(
            "Tiffinly Canteen", LocalTime.MIDNIGHT, ReceiptMode.DETAILED, "Thank you",
            PaymentMode.CASH, true, false, 12, "D:/backups", 30);
    private static final Clock FIXED =
            Clock.fixed(Instant.parse("2026-12-09T05:00:00Z"), ZoneId.of("Asia/Kathmandu"));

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
    void everyScreenMatchesItsBaselineAtFourSizes() throws Exception {
        Files.createDirectories(ACTUAL);
        if (UPDATE) {
            Files.createDirectories(BASELINE);
        }
        List<String> problems = new ArrayList<>();
        int compared = 0;
        for (Locale locale : LOCALES) {
            Strings strings = new Strings(Locale.ENGLISH);
            Shell shell = onFxValue(() -> shell(strings));
            for (Size size : SIZES) {
                Scene scene = onFxValue(() -> scene(shell, size));
                onFx(() -> {
                    Motion.setReduced(true);
                    strings.setLocale(locale);
                });
                for (ViewId id : ViewId.values()) {
                    onFx(() -> {
                        shell.select(id);
                        Motion.setReduced(true);
                    });
                    // Let any view transition that started before settle.
                    Thread.sleep(400);
                    WritableImage image = onFxValue(() -> {
                        Motion.setReduced(true);
                        scene.getRoot().applyCss();
                        scene.getRoot().layout();
                        return scene.snapshot(null);
                    });
                    String name = id.name().toLowerCase(Locale.ROOT) + "-"
                            + locale.getLanguage() + "-" + size + ".png";
                    BufferedImage next = png(image);
                    Path baseline = BASELINE.resolve(name);
                    if (UPDATE) {
                        ImageIO.write(next, "png", baseline.toFile());
                        compared++;
                        continue;
                    }
                    if (!Files.exists(baseline)) {
                        problems.add(name + ": no baseline. Run with "
                                + "-Dtiffinly.baseline.update=true to create it.");
                        continue;
                    }
                    BufferedImage stored = ImageIO.read(baseline.toFile());
                    String difference = difference(stored, next);
                    if (difference != null) {
                        Path actual = ACTUAL.resolve(name);
                        ImageIO.write(next, "png", actual.toFile());
                        problems.add(name + ": " + difference + " (actual: " + actual + ")");
                    }
                    compared++;
                }
            }
        }
        assertEquals(56, compared, "four sizes, seven screens, two languages");
        assertTrue(problems.isEmpty(), String.join("\n", problems)
                + "\nAccept a deliberate change with -Dtiffinly.baseline.update=true.");
    }

    /** Null when the images match within the tolerance, else a short reason. */
    private static String difference(BufferedImage stored, BufferedImage next) {
        if (stored.getWidth() != next.getWidth() || stored.getHeight() != next.getHeight()) {
            return "size changed from " + stored.getWidth() + "x" + stored.getHeight()
                    + " to " + next.getWidth() + "x" + next.getHeight();
        }
        int width = next.getWidth();
        int height = next.getHeight();
        int changed = 0;
        int largest = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int left = stored.getRGB(x, y);
                int right = next.getRGB(x, y);
                int delta = Math.max(channelDelta(left >> 16, right >> 16),
                        Math.max(channelDelta(left >> 8, right >> 8),
                                channelDelta(left, right)));
                if (delta > CHANNEL_TOLERANCE) {
                    changed++;
                }
                largest = Math.max(largest, delta);
            }
        }
        double share = (double) changed / (width * height);
        if (share <= PIXEL_SHARE_TOLERANCE) {
            return null;
        }
        return String.format(Locale.ROOT, "%.2f%% of pixels changed (largest channel delta %d)",
                share * 100, largest);
    }

    private static int channelDelta(int left, int right) {
        return Math.abs((left & 0xff) - (right & 0xff));
    }

    private static BufferedImage png(WritableImage image) {
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        int[] pixels = new int[width * height];
        image.getPixelReader().getPixels(0, 0, width, height,
                PixelFormat.getIntArgbInstance(), pixels, 0, width);
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        out.setRGB(0, 0, width, height, pixels, 0, width);
        return out;
    }

    private static Scene scene(Shell shell, Size size) {
        // A node belongs to one scene; free it from the previous size first.
        if (shell.node().getScene() != null) {
            shell.node().getScene().setRoot(new javafx.scene.layout.Pane());
        }
        Scene scene = new Scene(shell.node(), size.width(), size.height());
        scene.getStylesheets().add(
                VisualBaselineTest.class.getResource("/ui/app.css").toExternalForm());
        scene.getRoot().applyCss();
        scene.getRoot().layout();
        return scene;
    }

    private static Shell shell(Strings strings) {
        Fonts.load();
        DemoStore demo = demoStore();
        demo.adjust(MOMO, 1);
        DemoOrder ready = demo.save("s1", DemoPayment.CASH);
        demo.setStatus(ready.id(), DemoStatus.READY);
        demo.adjust(MOMO, 2);
        demo.save("s1", DemoPayment.UNPAID);
        demo.adjust(TEA, 1);
        demo.save("s2", DemoPayment.CASH);
        return new Shell(strings, menuService(), cashService(),
                orderService(), mock(PaymentService.class),
                com.progyan.tiffinly.reports.ReportFixtures.service(),
                mock(PrintService.class), mock(AnnouncementService.class),
                new ReadyBoardState(), demo, settingsService());
    }

    /** Orders reads saved orders; three rows keep its baseline meaningful. */
    private static OrderService orderService() {
        OrderService orders = mock(OrderService.class);
        when(orders.activeOrders()).thenReturn(List.of(
                order("o3", 3, OrderStatus.READY, PaymentStatus.PAID),
                order("o2", 2, OrderStatus.PENDING, PaymentStatus.UNPAID),
                order("o1", 1, OrderStatus.PENDING, PaymentStatus.PAID)));
        return orders;
    }

    private static Order order(String id, int token, OrderStatus status, PaymentStatus payment) {
        long total = 8000L * token;
        return new Order(id, java.time.LocalDate.of(2026, 12, 10), token,
                "ORD-20261210-%05d".formatted(token), status, payment, total, null, "s1",
                "2026-12-10T09:00:00+05:45", "2026-12-10T09:00:00+05:45", null, null, null,
                List.of(new OrderLine(id + "-l1", "i1", "Veg Momo", 8000, token, total)));
    }

    private static DemoStore demoStore() {
        try {
            Path dir = Files.createDirectories(
                    Path.of("target", "visual-baseline", UUID.randomUUID().toString()));
            return new DemoStore(dir.resolve("demo-state.tsv"), FIXED);
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static MenuService menuService() {
        MenuService menu = mock(MenuService.class);
        when(menu.categories(false)).thenReturn(List.of(SNACKS));
        when(menu.categories(true)).thenReturn(List.of(SNACKS));
        when(menu.items(false)).thenReturn(List.of(MOMO, TEA));
        when(menu.items(true)).thenReturn(List.of(MOMO, TEA));
        return menu;
    }

    private static CashService cashService() {
        CashService cash = mock(CashService.class);
        when(cash.currentSession()).thenReturn(java.util.Optional.empty());
        return cash;
    }

    private static SettingsService settingsService() {
        SettingsService settings = mock(SettingsService.class);
        when(settings.current()).thenReturn(SETTINGS);
        when(settings.reduceMotion()).thenReturn(false);
        return settings;
    }

    private static void onFx(Action action) throws Exception {
        onFxValue(() -> {
            action.run();
            return null;
        });
    }

    private static <T> T onFxValue(Value<T> action) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<T> value = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Platform.runLater(() -> {
            try {
                value.set(action.get());
            } catch (Throwable throwable) {
                failure.set(throwable);
            } finally {
                done.countDown();
            }
        });
        assertTrue(done.await(20, TimeUnit.SECONDS), "FX task did not finish");
        if (failure.get() != null) {
            if (failure.get() instanceof AssertionError error) {
                throw error;
            }
            throw new AssertionError(failure.get());
        }
        return value.get();
    }

    private record Size(int width, int height) {
        @Override
        public String toString() {
            return width + "x" + height;
        }
    }

    @FunctionalInterface
    private interface Action {
        void run() throws Exception;
    }

    @FunctionalInterface
    private interface Value<T> {
        T get() throws Exception;
    }
}
