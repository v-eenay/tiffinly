package com.progyan.tiffinly.menu;

import com.progyan.tiffinly.common.AppIdentity;
import com.progyan.tiffinly.common.Ids;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Menu rules: names are unique per branch, prices are nonnegative paisa, order is a
 * stored position and archive never deletes.
 *
 * <p>Write methods run in one short transaction, so an archive cascade cannot leave
 * a category archived with live items. Availability and archive stay separate:
 * unavailable hides a category or item from new orders, archived retires it.
 */
@Service
public class MenuServiceImpl implements MenuService {

    private final JdbcMenuRepository repository;
    private final AppIdentity identity;
    private final Clock clock;

    MenuServiceImpl(JdbcMenuRepository repository, AppIdentity identity, Clock clock) {
        this.repository = repository;
        this.identity = identity;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Category> categories(boolean includeArchived) {
        return repository.categories(identity.branchId(), includeArchived);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MenuItem> items(boolean includeArchived) {
        return repository.items(identity.branchId(), includeArchived);
    }

    @Override
    @Transactional
    public String createCategory(String name) {
        String branchId = identity.branchId();
        String cleaned = requireName(name);
        if (repository.categoryNameTaken(branchId, cleaned, null)) {
            throw new MenuException(MenuException.Reason.DUPLICATE_NAME);
        }
        String id = Ids.newId();
        repository.insertCategory(id, branchId, cleaned, repository.nextCategorySort(branchId), now());
        return id;
    }

    @Override
    @Transactional
    public void renameCategory(String categoryId, String name) {
        String branchId = identity.branchId();
        requireCategory(categoryId, branchId);
        String cleaned = requireName(name);
        if (repository.categoryNameTaken(branchId, cleaned, categoryId)) {
            throw new MenuException(MenuException.Reason.DUPLICATE_NAME);
        }
        repository.updateCategoryName(categoryId, branchId, cleaned, now());
    }

    @Override
    @Transactional
    public void setCategoryAvailable(String categoryId, boolean available) {
        String branchId = identity.branchId();
        requireCategory(categoryId, branchId);
        repository.updateCategoryAvailable(categoryId, branchId, available, now());
    }

    @Override
    @Transactional
    public void archiveCategory(String categoryId) {
        String branchId = identity.branchId();
        requireCategory(categoryId, branchId);
        String now = now();
        repository.updateCategoryArchived(categoryId, branchId, true, now);
        repository.archiveItemsOfCategory(categoryId, branchId, now);
    }

    @Override
    @Transactional
    public void unarchiveCategory(String categoryId) {
        String branchId = identity.branchId();
        requireCategory(categoryId, branchId);
        repository.updateCategoryArchived(categoryId, branchId, false, now());
    }

    @Override
    @Transactional
    public void moveCategory(String categoryId, int offset) {
        String branchId = identity.branchId();
        requireCategory(categoryId, branchId);
        List<String> ids = repository.categories(branchId, true).stream().map(Category::id).toList();
        renumber(ids, categoryId, offset, (id, position) ->
                repository.updateCategorySort(id, branchId, position, now()));
    }

    @Override
    @Transactional
    public String createItem(String categoryId, String name, long pricePaisa) {
        String branchId = identity.branchId();
        requireCategory(categoryId, branchId);
        String cleaned = requireName(name);
        requirePrice(pricePaisa);
        if (repository.itemNameTaken(branchId, cleaned, null)) {
            throw new MenuException(MenuException.Reason.DUPLICATE_NAME);
        }
        String id = Ids.newId();
        repository.insertItem(id, branchId, categoryId, cleaned, pricePaisa,
                repository.nextItemSort(categoryId, branchId), now());
        return id;
    }

    @Override
    @Transactional
    public void updateItem(String itemId, String name, long pricePaisa) {
        String branchId = identity.branchId();
        requireItem(itemId, branchId);
        String cleaned = requireName(name);
        requirePrice(pricePaisa);
        if (repository.itemNameTaken(branchId, cleaned, itemId)) {
            throw new MenuException(MenuException.Reason.DUPLICATE_NAME);
        }
        repository.updateItem(itemId, branchId, cleaned, pricePaisa, now());
    }

    @Override
    @Transactional
    public void setItemAvailable(String itemId, boolean available) {
        String branchId = identity.branchId();
        requireItem(itemId, branchId);
        repository.updateItemAvailable(itemId, branchId, available, now());
    }

    @Override
    @Transactional
    public void archiveItem(String itemId) {
        String branchId = identity.branchId();
        requireItem(itemId, branchId);
        repository.updateItemArchived(itemId, branchId, true, now());
    }

    @Override
    @Transactional
    public void unarchiveItem(String itemId) {
        String branchId = identity.branchId();
        requireItem(itemId, branchId);
        repository.updateItemArchived(itemId, branchId, false, now());
    }

    @Override
    @Transactional
    public void moveItem(String itemId, int offset) {
        String branchId = identity.branchId();
        MenuItem item = requireItem(itemId, branchId);
        List<String> ids = repository.items(branchId, true).stream()
                .filter(candidate -> candidate.categoryId().equals(item.categoryId()))
                .map(MenuItem::id)
                .toList();
        renumber(ids, itemId, offset, (id, position) ->
                repository.updateItemSort(id, branchId, position, now()));
    }

    /** Swap one row with its neighbour and rewrite positions, so order stays contiguous. */
    private void renumber(List<String> ids, String movedId, int offset, PositionWriter writer) {
        int index = ids.indexOf(movedId);
        List<String> ordered = new ArrayList<>(ids);
        int target = index + offset;
        if (target < 0 || target >= ordered.size()) {
            return;
        }
        Collections.swap(ordered, index, target);
        for (int position = 0; position < ordered.size(); position++) {
            writer.write(ordered.get(position), position);
        }
    }

    private Category requireCategory(String categoryId, String branchId) {
        return repository.category(categoryId, branchId)
                .orElseThrow(() -> new MenuException(MenuException.Reason.NOT_FOUND));
    }

    private MenuItem requireItem(String itemId, String branchId) {
        return repository.item(itemId, branchId)
                .orElseThrow(() -> new MenuException(MenuException.Reason.NOT_FOUND));
    }

    private static String requireName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty()) {
            throw new MenuException(MenuException.Reason.NAME_REQUIRED);
        }
        return name;
    }

    private static void requirePrice(long pricePaisa) {
        if (pricePaisa < 0) {
            throw new MenuException(MenuException.Reason.PRICE_INVALID);
        }
    }

    private String now() {
        return OffsetDateTime.now(clock).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    @FunctionalInterface
    private interface PositionWriter {
        void write(String id, int position);
    }
}
