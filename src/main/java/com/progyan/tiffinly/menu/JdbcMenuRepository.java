package com.progyan.tiffinly.menu;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * SQL for categories and items. Package-private: other modules reach the menu
 * through {@link MenuService}. Every statement is branch-scoped and binds values.
 */
@Repository
class JdbcMenuRepository {

    private static final RowMapper<Category> CATEGORY = (resultSet, rowNumber) -> new Category(
            resultSet.getString("id"),
            resultSet.getString("name"),
            resultSet.getInt("sort_order"),
            resultSet.getInt("available") == 1,
            resultSet.getInt("archived") == 1);

    private static final RowMapper<MenuItem> ITEM = (resultSet, rowNumber) -> new MenuItem(
            resultSet.getString("id"),
            resultSet.getString("category_id"),
            resultSet.getString("name"),
            resultSet.getLong("price_paisa"),
            resultSet.getInt("sort_order"),
            resultSet.getInt("available") == 1,
            resultSet.getInt("archived") == 1);

    private final JdbcTemplate jdbc;

    JdbcMenuRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Category> categories(String branchId, boolean includeArchived) {
        return jdbc.query(
                "SELECT id, name, sort_order, available, archived FROM categories"
                        + " WHERE branch_id = ?"
                        + (includeArchived ? "" : " AND archived = 0")
                        + " ORDER BY sort_order, name",
                CATEGORY, branchId);
    }

    Optional<Category> category(String categoryId, String branchId) {
        return jdbc.query(
                        "SELECT id, name, sort_order, available, archived FROM categories"
                                + " WHERE id = ? AND branch_id = ?",
                        CATEGORY, categoryId, branchId)
                .stream().findFirst();
    }

    List<MenuItem> items(String branchId, boolean includeArchived) {
        return jdbc.query(
                "SELECT id, category_id, name, price_paisa, sort_order, available, archived FROM menu_items"
                        + " WHERE branch_id = ?"
                        + (includeArchived ? "" : " AND archived = 0")
                        + " ORDER BY category_id, sort_order, name",
                ITEM, branchId);
    }

    Optional<MenuItem> item(String itemId, String branchId) {
        return jdbc.query(
                        "SELECT id, category_id, name, price_paisa, sort_order, available, archived FROM menu_items"
                                + " WHERE id = ? AND branch_id = ?",
                        ITEM, itemId, branchId)
                .stream().findFirst();
    }

    void insertCategory(String id, String branchId, String name, int sortOrder, String now) {
        jdbc.update("INSERT INTO categories"
                        + " (id, branch_id, name, sort_order, available, archived, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, 1, 0, ?, ?)",
                id, branchId, name, sortOrder, now, now);
    }

    void updateCategoryName(String categoryId, String branchId, String name, String now) {
        jdbc.update("UPDATE categories SET name = ?, updated_at = ? WHERE id = ? AND branch_id = ?",
                name, now, categoryId, branchId);
    }

    void updateCategoryAvailable(String categoryId, String branchId, boolean available, String now) {
        jdbc.update("UPDATE categories SET available = ?, updated_at = ? WHERE id = ? AND branch_id = ?",
                available ? 1 : 0, now, categoryId, branchId);
    }

    void updateCategoryArchived(String categoryId, String branchId, boolean archived, String now) {
        jdbc.update("UPDATE categories SET archived = ?, updated_at = ? WHERE id = ? AND branch_id = ?",
                archived ? 1 : 0, now, categoryId, branchId);
    }

    void updateCategorySort(String categoryId, String branchId, int sortOrder, String now) {
        jdbc.update("UPDATE categories SET sort_order = ?, updated_at = ? WHERE id = ? AND branch_id = ?",
                sortOrder, now, categoryId, branchId);
    }

    /** Archive cascade: the items that are still live go with their category. */
    void archiveItemsOfCategory(String categoryId, String branchId, String now) {
        jdbc.update("UPDATE menu_items SET archived = 1, updated_at = ?"
                        + " WHERE category_id = ? AND branch_id = ? AND archived = 0",
                now, categoryId, branchId);
    }

    int nextCategorySort(String branchId) {
        Integer highest = jdbc.queryForObject(
                "SELECT COALESCE(MAX(sort_order), -1) FROM categories WHERE branch_id = ?",
                Integer.class, branchId);
        return highest == null ? 0 : highest + 1;
    }

    boolean categoryNameTaken(String branchId, String name, String exceptId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM categories WHERE branch_id = ? AND name = ? AND id <> ?",
                Integer.class, branchId, name, exceptId == null ? "" : exceptId);
        return count != null && count > 0;
    }

    void insertItem(String id, String branchId, String categoryId, String name, long pricePaisa,
                    int sortOrder, String now) {
        jdbc.update("INSERT INTO menu_items"
                        + " (id, branch_id, category_id, name, price_paisa, available, archived,"
                        + " sort_order, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, 1, 0, ?, ?, ?)",
                id, branchId, categoryId, name, pricePaisa, sortOrder, now, now);
    }

    void updateItem(String itemId, String branchId, String name, long pricePaisa, String now) {
        jdbc.update("UPDATE menu_items SET name = ?, price_paisa = ?, updated_at = ?"
                        + " WHERE id = ? AND branch_id = ?",
                name, pricePaisa, now, itemId, branchId);
    }

    void updateItemAvailable(String itemId, String branchId, boolean available, String now) {
        jdbc.update("UPDATE menu_items SET available = ?, updated_at = ? WHERE id = ? AND branch_id = ?",
                available ? 1 : 0, now, itemId, branchId);
    }

    void updateItemArchived(String itemId, String branchId, boolean archived, String now) {
        jdbc.update("UPDATE menu_items SET archived = ?, updated_at = ? WHERE id = ? AND branch_id = ?",
                archived ? 1 : 0, now, itemId, branchId);
    }

    void updateItemSort(String itemId, String branchId, int sortOrder, String now) {
        jdbc.update("UPDATE menu_items SET sort_order = ?, updated_at = ? WHERE id = ? AND branch_id = ?",
                sortOrder, now, itemId, branchId);
    }

    int nextItemSort(String categoryId, String branchId) {
        Integer highest = jdbc.queryForObject(
                "SELECT COALESCE(MAX(sort_order), -1) FROM menu_items WHERE category_id = ? AND branch_id = ?",
                Integer.class, categoryId, branchId);
        return highest == null ? 0 : highest + 1;
    }

    boolean itemNameTaken(String branchId, String name, String exceptId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM menu_items WHERE branch_id = ? AND name = ? AND id <> ?",
                Integer.class, branchId, name, exceptId == null ? "" : exceptId);
        return count != null && count > 0;
    }
}
