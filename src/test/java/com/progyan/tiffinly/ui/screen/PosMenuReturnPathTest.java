package com.progyan.tiffinly.ui.screen;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.settings.PaymentMode;
import com.progyan.tiffinly.ui.i18n.Strings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The reported menu staleness, against the real service and a real database.
 *
 * <p>The POS reads its catalog again in {@code onShown()}, which the shell calls when
 * the operator returns to the screen. This test writes a real menu change and then
 * asks the screen the same way the shell does. It shows whether the return path is
 * correct before a live-update event is added on top.
 */
@SpringBootTest
class PosMenuReturnPathTest {

    private static final Path DATA_DIR = tempDirectory();

    @DynamicPropertySource
    static void dataDirectory(DynamicPropertyRegistry registry) {
        registry.add("tiffinly.data-dir", DATA_DIR::toString);
    }

    @Autowired
    MenuService menu;

    @Autowired
    CashService cash;

    @Autowired
    OrderService orders;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeAll
    static void startToolkit() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        try {
            Platform.startup(started::countDown);
        } catch (IllegalStateException alreadyRunning) {
            started.countDown();
        }
        assertTrue(started.await(15, TimeUnit.SECONDS), "JavaFX toolkit did not start");
        Platform.setImplicitExit(false);
    }

    @BeforeEach
    void clearMenu() {
        jdbc.update("DELETE FROM menu_items");
        jdbc.update("DELETE FROM categories");
    }

    @Test
    void aPriceChangeShowsAfterThePosIsShownAgain() throws Exception {
        String snacks = menu.createCategory("Snacks");
        String momo = menu.createItem(snacks, "Veg Momo", 8000);

        PosView view = openPos();
        awaitFx("the old price loads", () -> tilePrices(view).contains("Rs 80.00"));

        // The real service writes and commits, as the Menu screen does.
        menu.updateItem(momo, "Veg Momo", 12500);

        // What the shell does when the operator returns to the POS.
        onFx(view::onShown);

        awaitFx("the new price shows", () -> tilePrices(view).contains("Rs 125.00"));
    }

    @Test
    void aNewItemAndCategoryShowAfterThePosIsShownAgain() throws Exception {
        String snacks = menu.createCategory("Snacks");
        menu.createItem(snacks, "Veg Momo", 8000);

        PosView view = openPos();
        awaitFx("the first item loads", () -> itemNames(view).contains("Veg Momo"));

        String drinks = menu.createCategory("Drinks");
        menu.createItem(drinks, "Milk Tea", 3000);
        // A new item in the category that is already on screen must appear too.
        menu.createItem(snacks, "Chowmein", 12000);

        onFx(view::onShown);

        awaitFx("the new item shows", () -> itemNames(view).contains("Chowmein"));
        onFx(() -> assertTrue(view.lookupAll(".category-button").size() == 2,
                "the new category gets a tab on return"));
    }

    private PosView openPos() throws Exception {
        PosView[] holder = new PosView[1];
        onFx(() -> {
            PosView view = new PosView(new Strings(Locale.ENGLISH), menu, cash, orders,
                    PaymentMode.CASH);
            new Scene(view, 1024, 700).getStylesheets().add(
                    PosMenuReturnPathTest.class.getResource("/ui/app.css").toExternalForm());
            view.applyCss();
            view.layout();
            holder[0] = view;
        });
        return holder[0];
    }

    private static List<String> tilePrices(PosView view) {
        return view.lookupAll(".item-button").stream()
                .map(Button.class::cast)
                .map(Button::getGraphic)
                .filter(Label.class::isInstance)
                .map(node -> ((Label) node).getText())
                .toList();
    }

    private static List<String> itemNames(PosView view) {
        return view.lookupAll(".item-button").stream()
                .map(Button.class::cast)
                .map(Button::getText)
                .toList();
    }

    private static void awaitFx(String what, BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (System.nanoTime() < deadline) {
            boolean[] ready = new boolean[1];
            onFx(() -> ready[0] = condition.getAsBoolean());
            if (ready[0]) {
                return;
            }
            Thread.sleep(25);
        }
        fail("not ready within 8s: " + what);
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
        assertTrue(done.await(15, TimeUnit.SECONDS), "FX task did not finish");
        if (failure[0] != null) {
            throw new AssertionError(failure[0]);
        }
    }

    private static Path tempDirectory() {
        try {
            return Files.createDirectories(
                    Path.of("target", "pos-return-test", UUID.randomUUID().toString()));
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
