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
import javafx.scene.control.CheckBox;
import javafx.scene.control.TableView;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The Menu screen against a stub service: rows load off the FX thread, the item
 * table follows the selected category, and archived rows stay hidden until asked
 * for.
 */
class MenuViewTest {

    private static final Category SNACKS = new Category("c1", "Snacks", 0, true, false);
    private static final Category DRINKS = new Category("c2", "Drinks", 1, true, false);
    private static final Category SWEETS = new Category("c3", "Sweets", 2, false, true);
    private static final MenuItem MOMO = new MenuItem("i1", "c1", "Veg Momo", 8000, 0, true, false);
    private static final MenuItem SAMOSA = new MenuItem("i2", "c1", "Samosa", 3000, 1, true, false);
    private static final MenuItem TEA = new MenuItem("i3", "c2", "Milk Tea", 3000, 0, true, false);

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
    void showsCategoriesAndTheSelectedCategorysItems() throws Exception {
        MenuService menu = mock(MenuService.class);
        when(menu.categories(false)).thenReturn(List.of(SNACKS, DRINKS));
        when(menu.items(false)).thenReturn(List.of(MOMO, SAMOSA, TEA));

        MenuView view = open(menu);
        awaitFx("categories load", () -> categoryTable(view).getItems().size() == 2);

        onFxThread(() -> {
            assertEquals("Snacks", categoryTable(view).getItems().getFirst().name());
            assertEquals(List.of("Veg Momo", "Samosa"), itemNames(view),
                    "only the selected category's items are listed");
            assertFalse(itemNames(view).contains("Milk Tea"));
        });

        onFxThread(() -> categoryTable(view).getSelectionModel().select(1));

        onFxThread(() -> assertEquals(List.of("Milk Tea"), itemNames(view)));
    }

    @Test
    void showArchivedRevealsArchivedCategories() throws Exception {
        MenuService menu = mock(MenuService.class);
        when(menu.categories(false)).thenReturn(List.of(SNACKS, DRINKS));
        when(menu.categories(true)).thenReturn(List.of(SNACKS, DRINKS, SWEETS));
        when(menu.items(false)).thenReturn(List.of(MOMO));
        when(menu.items(true)).thenReturn(List.of(MOMO));

        MenuView view = open(menu);
        awaitFx("categories load", () -> categoryTable(view).getItems().size() == 2);

        CheckBox showArchived = (CheckBox) view.lookup(".check-box");
        assertNotNull(showArchived, "the Show archived toggle should exist");
        onFxThread(() -> showArchived.setSelected(true));

        awaitFx("archived category appears", () -> categoryTable(view).getItems().size() == 3);
        onFxThread(() -> assertEquals("Sweets", categoryTable(view).getItems().getLast().name()));
    }

    private static MenuView open(MenuService menu) throws Exception {
        MenuView[] holder = new MenuView[1];
        onFxThread(() -> holder[0] = new MenuView(new Strings(Locale.ENGLISH), menu));
        return holder[0];
    }

    @SuppressWarnings("unchecked")
    private static TableView<Category> categoryTable(MenuView view) {
        return (TableView<Category>) view.lookup(".category-table");
    }

    @SuppressWarnings("unchecked")
    private static TableView<MenuItem> itemTable(MenuView view) {
        return (TableView<MenuItem>) view.lookup(".item-table");
    }

    private static List<String> itemNames(MenuView view) {
        return itemTable(view).getItems().stream().map(MenuItem::name).toList();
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
