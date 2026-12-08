package com.progyan.tiffinly.menu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Menu rules against a real migrated file-backed database, real transactions and the
 * real service wiring: ordering, availability, archive cascade and validation.
 */
@SpringBootTest
class MenuServiceTest {

    private static final Path DATA_DIR = tempDirectory();

    @DynamicPropertySource
    static void dataDirectory(DynamicPropertyRegistry registry) {
        registry.add("tiffinly.data-dir", DATA_DIR::toString);
    }

    @Autowired
    MenuService menu;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void clearMenu() {
        jdbc.update("DELETE FROM menu_items");
        jdbc.update("DELETE FROM categories");
    }

    @Test
    void keepsCreationOrderAndAppendsNewCategories() {
        String snacks = menu.createCategory("Snacks");
        String drinks = menu.createCategory("  Drinks  ");

        assertThat(menu.categories(false))
                .extracting(Category::id, Category::name, Category::sortOrder)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(snacks, "Snacks", 0),
                        org.assertj.core.groups.Tuple.tuple(drinks, "Drinks", 1));
    }

    @Test
    void rejectsBlankAndDuplicateCategoryNames() {
        menu.createCategory("Snacks");

        assertThat(reasonOf(() -> menu.createCategory("   ")))
                .isEqualTo(MenuException.Reason.NAME_REQUIRED);
        assertThat(reasonOf(() -> menu.createCategory("Snacks")))
                .isEqualTo(MenuException.Reason.DUPLICATE_NAME);
        assertThat(reasonOf(() -> menu.createCategory("Drinks")))
                .as("a distinct name is accepted")
                .isNull();
    }

    @Test
    void availabilityIsSeparateFromArchive() {
        String category = menu.createCategory("Snacks");

        menu.setCategoryAvailable(category, false);

        Category updated = menu.categories(false).getFirst();
        assertThat(updated.available()).isFalse();
        assertThat(updated.archived()).isFalse();
        assertThat(updated.name()).isEqualTo("Snacks");
    }

    @Test
    void archivingACategoryArchivesItsLiveItemsAndUnarchiveDoesNotRestoreThem() {
        String category = menu.createCategory("Snacks");
        menu.createItem(category, "Momo", 8000);
        menu.createItem(category, "Samosa", 3000);
        menu.archiveItem(menu.items(false).getFirst().id());

        menu.archiveCategory(category);

        assertThat(menu.categories(false)).isEmpty();
        assertThat(menu.items(false)).isEmpty();
        assertThat(menu.items(true)).extracting(MenuItem::archived).containsOnly(true);

        menu.unarchiveCategory(category);

        assertThat(menu.categories(false)).extracting(Category::name).containsExactly("Snacks");
        assertThat(menu.items(false)).as("items keep their own archive state").isEmpty();
        assertThat(menu.items(true)).hasSize(2);
    }

    @Test
    void validatesItemNamesAndPrices() {
        String category = menu.createCategory("Snacks");

        assertThat(reasonOf(() -> menu.createItem(category, "Momo", -1)))
                .isEqualTo(MenuException.Reason.PRICE_INVALID);
        assertThat(reasonOf(() -> menu.createItem(category, "  ", 100)))
                .isEqualTo(MenuException.Reason.NAME_REQUIRED);
        assertThat(reasonOf(() -> menu.createItem("missing", "Momo", 100)))
                .isEqualTo(MenuException.Reason.NOT_FOUND);

        menu.createItem(category, "Momo", 0);
        assertThat(reasonOf(() -> menu.createItem(category, "Momo", 500)))
                .isEqualTo(MenuException.Reason.DUPLICATE_NAME);
        assertThat(menu.items(false)).extracting(MenuItem::pricePaisa).containsExactly(0L);
    }

    @Test
    void editsAnItemsNameAndPrice() {
        String category = menu.createCategory("Snacks");
        String item = menu.createItem(category, "Momo", 8000);

        menu.updateItem(item, " Fried Momo ", 9500);

        MenuItem updated = menu.items(false).getFirst();
        assertThat(updated.name()).isEqualTo("Fried Momo");
        assertThat(updated.pricePaisa()).isEqualTo(9500);
        assertThat(updated.categoryId()).isEqualTo(category);
    }

    @Test
    void movingReordersAndStopsAtTheEnds() {
        String first = menu.createCategory("A");
        menu.createCategory("B");
        String third = menu.createCategory("C");

        menu.moveCategory(third, -1);

        assertThat(names()).containsExactly("A", "C", "B");

        menu.moveCategory(first, -1);

        assertThat(names()).as("a move off the top does nothing").containsExactly("A", "C", "B");
        assertThat(menu.categories(true)).extracting(Category::sortOrder).containsExactly(0, 1, 2);
    }

    @Test
    void movingItemsReordersWithinTheirCategory() {
        String snacks = menu.createCategory("Snacks");
        String drinks = menu.createCategory("Drinks");
        menu.createItem(snacks, "Momo", 8000);
        String tea = menu.createItem(drinks, "Tea", 3000);
        menu.createItem(drinks, "Coffee", 4000);

        menu.moveItem(tea, 1);

        assertThat(menu.items(false).stream()
                .filter(item -> item.categoryId().equals(drinks))
                .map(MenuItem::name)
                .toList())
                .containsExactly("Coffee", "Tea");
    }

    private List<String> names() {
        return menu.categories(true).stream().map(Category::name).toList();
    }

    private static MenuException.Reason reasonOf(ThrowableAssert.ThrowingCallable call) {
        try {
            call.call();
            return null;
        } catch (MenuException expected) {
            return expected.reason();
        } catch (Throwable unexpected) {
            throw new AssertionError(unexpected);
        }
    }

    /** Under target/, so `mvn clean` removes it; the database outlives one test method. */
    private static Path tempDirectory() {
        try {
            return Files.createDirectories(Path.of("target", "menu-test", UUID.randomUUID().toString()));
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
