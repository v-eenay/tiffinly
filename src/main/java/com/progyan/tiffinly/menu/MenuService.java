package com.progyan.tiffinly.menu;

import java.util.List;

/**
 * The menu catalog: categories and items, their order, availability and archive
 * state.
 *
 * <p>Archive is not deletion: archived rows keep their history and can be
 * unarchived. A category's availability hides it and its items from new orders;
 * archiving a category also archives its unarchived items. Orders and the POS
 * read the menu through this interface, never a repository.
 */
public interface MenuService {

    /** Categories in display order; archived ones only when asked for. */
    List<Category> categories(boolean includeArchived);

    /**
     * Every item, in stored order and grouped by category id; use
     * {@code categoryId} to place them under the categories' own order.
     */
    List<MenuItem> items(boolean includeArchived);

    /** @return the new category's id */
    String createCategory(String name);

    void renameCategory(String categoryId, String name);

    void setCategoryAvailable(String categoryId, boolean available);

    /** Archives the category and its unarchived items in one transaction. */
    void archiveCategory(String categoryId);

    /** Unarchives the category only; its items keep their own archive state. */
    void unarchiveCategory(String categoryId);

    /** Moves a category up (-1) or down (+1); a move off either end does nothing. */
    void moveCategory(String categoryId, int offset);

    /** @return the new item's id */
    String createItem(String categoryId, String name, long pricePaisa);

    void updateItem(String itemId, String name, long pricePaisa);

    void setItemAvailable(String itemId, boolean available);

    void archiveItem(String itemId);

    void unarchiveItem(String itemId);

    void moveItem(String itemId, int offset);
}
