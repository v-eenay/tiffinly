package com.progyan.tiffinly.ui.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.progyan.tiffinly.menu.Category;
import com.progyan.tiffinly.menu.MenuItem;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.ui.i18n.Strings;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.VBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The POS screen against a stub menu: only available categories get a tab, an
 * unavailable item stays visible but disabled, and the cart totals in paisa.
 */
class PosViewTest {

    private static final Category SNACKS = new Category("c1", "Snacks", 0, true, false);
    private static final Category DRINKS = new Category("c2", "Drinks", 1, false, false);
    private static final MenuItem MOMO = new MenuItem("i1", "c1", "Veg Momo", 8000, 0, true, false);
    private static final MenuItem TEA = new MenuItem("i2", "c1", "Milk Tea", 3000, 1, false, false);
    private static final MenuItem COFFEE = new MenuItem("i3", "c1", "Coffee", 4000, 2, true, false);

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
    void hidesTheTabOfAnUnavailableCategoryAndDisablesUnavailableItems() throws Exception {
        PosView view = open();
        awaitFx("catalog loads", () -> view.lookupAll(".category-button").size() == 1);

        onFxThread(() -> {
            assertEquals("Snacks", ((ToggleButton) view.lookup(".category-button")).getText(),
                    "only the available category gets a tab");
            assertEquals(List.of("Veg Momo", "Milk Tea", "Coffee"), itemNames(view));
            assertTrue(itemButton(view, "Milk Tea").isDisabled(),
                    "an unavailable item stays visible but cannot be added");
            assertFalse(itemButton(view, "Veg Momo").isDisabled());
        });
    }

    @Test
    void addsItemsToTheCartAndTotalsThem() throws Exception {
        PosView view = open();
        awaitFx("catalog loads", () -> view.lookupAll(".item-button").size() == 3);

        onFxThread(() -> itemButton(view, "Veg Momo").fire());
        onFxThread(() -> itemButton(view, "Veg Momo").fire());

        onFxThread(() -> {
            assertEquals(1, view.lookupAll(".cart-line").size(), "the same item stays one line");
            assertEquals("2", quantityOf(view), "clicking again raises the quantity");
            assertEquals("Rs 160.00", total(view).getText());
        });

        onFxThread(() -> quantityButton(view, "\u2212").fire());

        onFxThread(() -> {
            assertEquals("1", quantityOf(view));
            assertEquals("Rs 80.00", total(view).getText());
        });

        onFxThread(() -> strings.setLocale(Locale.forLanguageTag("ne")));

        onFxThread(() -> assertEquals("रू 80.00", total(view).getText(),
                "the total follows the language switch"));
    }

    private Strings strings;

    private PosView open() throws Exception {
        MenuService menu = mock(MenuService.class);
        when(menu.categories(false)).thenReturn(List.of(SNACKS, DRINKS));
        when(menu.items(false)).thenReturn(List.of(MOMO, TEA, COFFEE));

        strings = new Strings(Locale.ENGLISH);
        PosView[] holder = new PosView[1];
        onFxThread(() -> {
            PosView view = new PosView(strings, menu);
            // A scene installs the skins, so ScrollPane content joins the graph.
            new Scene(view, 1024, 700).getStylesheets().add(
                    PosViewTest.class.getResource("/ui/app.css").toExternalForm());
            view.applyCss();
            view.layout();
            holder[0] = view;
        });
        return holder[0];
    }

    private static List<String> itemNames(PosView view) {
        return view.lookupAll(".item-button").stream()
                .map(node -> {
                    VBox graphic = (VBox) ((Button) node).getGraphic();
                    return ((Label) graphic.getChildren().getFirst()).getText();
                })
                .toList();
    }

    private static Button itemButton(PosView view, String name) {
        return view.lookupAll(".item-button").stream()
                .map(Button.class::cast)
                .filter(button -> ((VBox) button.getGraphic()).getChildren().getFirst() instanceof Label label
                        && label.getText().equals(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no item button: " + name));
    }

    private static Label total(PosView view) {
        Label total = (Label) view.lookup(".total-value");
        assertNotNull(total, "the total should be on screen");
        return total;
    }

    private static String quantityOf(PosView view) {
        return ((Label) view.lookup(".qty-value")).getText();
    }

    private static Button quantityButton(PosView view, String text) {
        Node line = view.lookup(".cart-line");
        return ((Parent) line).lookupAll(".qty-button").stream()
                .map(Button.class::cast)
                .filter(button -> button.getText().equals(text))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no quantity button: " + text));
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
