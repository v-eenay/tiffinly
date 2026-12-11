package com.progyan.tiffinly.ui.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.cash.CashSession;
import com.progyan.tiffinly.ui.i18n.Strings;
import java.time.LocalDate;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The Cash screen against a stub service: the open form when no session is open, the
 * open session with its float, and the opening action reading paisa from the field.
 */
class CashViewTest {

    private static final CashSession OPEN = new CashSession("s1", LocalDate.of(2026, 12, 8),
            "2026-12-08T09:15:00+05:45", "u1", 10000, null, null, null, null, null, null);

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

    @Test
    void showsTheOpenFormWhenNoSessionIsOpen() throws Exception {
        CashService cash = mock(CashService.class);
        when(cash.currentSession()).thenReturn(Optional.empty());

        CashView view = open(cash);
        awaitFx("open form", () -> view.lookup(".cash-open") != null);

        onFxThread(() -> {
            assertNotNull(view.lookup(".cash-open"), "the operator can open a session");
            assertNull(view.lookup(".cash-close"));
            assertNull(view.lookup(".cash-summary"));
            assertEquals(1, view.lookupAll(".cash-pane").size(),
                    "with no session, one card holds the form and no hollow box sits beside it");
            long instructions = view.lookupAll(".hint").stream()
                    .map(node -> ((Label) node).getText())
                    .filter("Count the cash in the drawer before the first order."::equals)
                    .count();
            assertEquals(1, instructions, "the instruction is not said twice");
        });
    }

    @Test
    void showsTheOpenSessionWithItsOpeningFloat() throws Exception {
        CashService cash = mock(CashService.class);
        when(cash.currentSession()).thenReturn(Optional.of(OPEN));

        CashView view = open(cash);
        awaitFx("open session", () -> view.lookup(".cash-close") != null);

        onFxThread(() -> {
            assertNotNull(view.lookup(".cash-close"), "the open session can be closed");
            assertNull(view.lookup(".cash-open"), "no second session can be opened");
            assertTrue(view.lookupAll(".cash-value").stream()
                    .map(node -> ((Label) node).getText())
                    .anyMatch("Rs 100.00"::equals), "the opening float is shown");
        });
    }

    @Test
    void opensASessionWithTheTypedFloat() throws Exception {
        CashService cash = mock(CashService.class);
        when(cash.currentSession()).thenReturn(Optional.empty());
        when(cash.open(12550)).thenReturn(OPEN);

        CashView view = open(cash);
        awaitFx("open form", () -> view.lookup(".cash-open") != null);

        onFxThread(() -> {
            ((TextField) view.lookup(".cash-float")).setText("125.50");
            ((Button) view.lookup(".cash-open")).fire();
        });
        awaitFx("session opens", () -> view.lookup(".cash-close") != null);

        verify(cash).open(12550);
        onFxThread(() -> assertNull(view.lookup(".cash-open")));
    }

    @Test
    void onShownReadsTheSessionAgain() throws Exception {
        CashService cash = mock(CashService.class);
        when(cash.currentSession()).thenReturn(Optional.empty());

        CashView view = open(cash);
        awaitFx("open form", () -> view.lookup(".cash-open") != null);

        // A session opened in another screen must show the next time this one is shown.
        when(cash.currentSession()).thenReturn(Optional.of(OPEN));
        onFxThread(view::onShown);

        awaitFx("the open session shows", () -> view.lookup(".cash-close") != null);
    }

    private static CashView open(CashService cash) throws Exception {
        CashView[] holder = new CashView[1];
        onFxThread(() -> holder[0] = new CashView(new Strings(java.util.Locale.ENGLISH), cash));
        return holder[0];
    }

    private static void awaitFx(String what, BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            if (onFx(condition)) {
                return;
            }
            Thread.sleep(25);
        }
        fail("not ready within 5s: " + what);
    }

    private static boolean onFx(BooleanSupplier condition) throws Exception {
        boolean[] result = new boolean[1];
        onFxThread(() -> result[0] = condition.getAsBoolean());
        return result[0];
    }

    private static void onFxThread(ThrowingRunnable action) throws Exception {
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
