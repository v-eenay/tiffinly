package com.progyan.tiffinly.ui.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.progyan.tiffinly.menu.MenuItem;
import com.progyan.tiffinly.ui.demo.DemoOrder;
import com.progyan.tiffinly.ui.demo.DemoPayment;
import com.progyan.tiffinly.ui.demo.DemoStatus;
import com.progyan.tiffinly.ui.demo.DemoStore;
import com.progyan.tiffinly.ui.i18n.Strings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Kitchen: pending and preparing cards only, with the large actions working on the store. */
class KitchenViewTest {

    private static final MenuItem MOMO = new MenuItem("i1", "c1", "Veg Momo", 8000, 0, true, false);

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
    void showsPendingAndPreparingCardsAndMovesThemOn() throws Exception {
        DemoStore demo = store();
        DemoOrder pending = save(demo, DemoPayment.CASH);
        DemoOrder preparing = save(demo, DemoPayment.CASH);
        demo.setStatus(preparing.id(), DemoStatus.PREPARING);
        DemoOrder ready = save(demo, DemoPayment.CASH);
        demo.setStatus(ready.id(), DemoStatus.READY);

        KitchenView view = open(demo);

        onFx(() -> assertEquals(2, view.lookupAll(".kitchen-card").size(),
                "ready orders leave the kitchen"));

        onFx(() -> {
            Parent first = (Parent) view.lookupAll(".kitchen-card").iterator().next();
            ((Button) first.lookup(".kitchen-ready")).fire();
        });

        onFx(() -> assertEquals(DemoStatus.READY,
                demo.order(pending.id()).orElseThrow().status()));
        awaitFx("the ready card leaves the grid", () -> view.lookupAll(".kitchen-card").size() == 1);
    }

    @Test
    void anEmptyKitchenSaysWhatToDoNext() throws Exception {
        KitchenView view = open(store());
        onFx(() -> assertTrue(view.lookupAll(".hint").stream()
                .map(node -> ((javafx.scene.control.Label) node).getText())
                .anyMatch("No orders are waiting in the kitchen."::equals)));
    }

    private static DemoStore store() throws IOException {
        Path dir = Files.createDirectories(
                Path.of("target", "kitchen-test", UUID.randomUUID().toString()));
        return new DemoStore(dir.resolve("demo-state.tsv"), Clock.systemDefaultZone());
    }

    private static DemoOrder save(DemoStore demo, DemoPayment payment) {
        demo.adjust(MOMO, 1);
        return demo.save("session-1", payment);
    }

    private KitchenView open(DemoStore demo) throws Exception {
        KitchenView[] holder = new KitchenView[1];
        onFx(() -> {
            KitchenView view = new KitchenView(new Strings(Locale.ENGLISH), demo);
            Scene scene = new Scene(view, 1024, 700);
            scene.getStylesheets().add(
                    KitchenViewTest.class.getResource("/ui/app.css").toExternalForm());
            view.applyCss();
            view.layout();
            holder[0] = view;
        });
        return holder[0];
    }

    private static void awaitFx(String what, BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            boolean[] result = new boolean[1];
            onFx(() -> result[0] = condition.getAsBoolean());
            if (result[0]) {
                return;
            }
            Thread.sleep(25);
        }
        fail("not ready within 5s: " + what);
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

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
