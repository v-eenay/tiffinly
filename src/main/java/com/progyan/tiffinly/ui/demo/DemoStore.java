package com.progyan.tiffinly.ui.demo;

import com.progyan.tiffinly.common.Ids;
import com.progyan.tiffinly.menu.MenuItem;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import javafx.application.Platform;

/**
 * The demo state behind the order screens: a cart, demo orders with tokens, and the
 * rules those orders may follow.
 *
 * <p>This is presentation stand-in data, not a service. It writes only to its own file
 * in the data directory so a demo can resume, never to the business database, and it
 * is deleted when the real orders feature lands. Methods are synchronized because the
 * POS saves off the FX thread while the other screens read on it.
 */
public final class DemoStore {

    private static final System.Logger LOG = System.getLogger(DemoStore.class.getName());
    private static final String HEADER = "# tiffinly demo state 1";

    private final Path file;
    private final Clock clock;
    private final List<DemoOrder> orders = new ArrayList<>();
    private final List<DemoLine> cart = new ArrayList<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    public DemoStore(Path file, Clock clock) {
        this.file = file;
        this.clock = clock;
        load();
    }

    /**
     * Told after every change, so several screens can show the same demo orders.
     * The listener is called on the FX thread; nothing here waits for it.
     */
    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    public synchronized List<DemoOrder> orders() {
        return List.copyOf(orders);
    }

    /** The demo business date: the date new tokens are numbered for. */
    public synchronized LocalDate today() {
        return LocalDate.now(clock);
    }

    public synchronized List<DemoLine> cart() {
        return List.copyOf(cart);
    }

    public synchronized void adjust(MenuItem item, int delta) {
        for (int index = 0; index < cart.size(); index++) {
            DemoLine line = cart.get(index);
            if (!line.itemId().equals(item.id())) {
                continue;
            }
            int next = line.quantity() + delta;
            if (next <= 0) {
                cart.remove(index);
            } else {
                cart.set(index, line.withQuantity(next));
            }
            persist();
            return;
        }
        if (delta > 0) {
            cart.add(new DemoLine(item.id(), item.name(), item.pricePaisa(), delta));
            persist();
        }
    }

    /** Changes an existing line by id, for the cart's +/- buttons. */
    public synchronized void change(String itemId, int delta) {
        for (int index = 0; index < cart.size(); index++) {
            DemoLine line = cart.get(index);
            if (!line.itemId().equals(itemId)) {
                continue;
            }
            int next = line.quantity() + delta;
            if (next <= 0) {
                cart.remove(index);
            } else {
                cart.set(index, line.withQuantity(next));
            }
            persist();
            return;
        }
    }

    public synchronized void setQuantity(String itemId, int quantity) {
        for (int index = 0; index < cart.size(); index++) {
            DemoLine line = cart.get(index);
            if (!line.itemId().equals(itemId)) {
                continue;
            }
            if (quantity <= 0) {
                cart.remove(index);
            } else {
                cart.set(index, line.withQuantity(quantity));
            }
            persist();
            return;
        }
    }

    public synchronized void clearCart() {
        cart.clear();
        persist();
    }

    public synchronized long cartTotalPaisa() {
        return cart.stream().mapToLong(DemoLine::lineTotalPaisa).sum();
    }

    /** Saves the cart as a demo order with the next token for the current business date. */
    public synchronized DemoOrder save(String sessionId, DemoPayment payment) {
        if (cart.isEmpty()) {
            throw new DemoException(DemoException.Reason.EMPTY_CART);
        }
        LocalDate date = LocalDate.now(clock);
        int token = nextToken(date);
        DemoOrder order = new DemoOrder(
                Ids.newId(),
                sessionId,
                date,
                token,
                "ORD-%s-%05d".formatted(date.format(DateTimeFormatter.BASIC_ISO_DATE), token),
                payment,
                DemoStatus.PENDING,
                OffsetDateTime.now(clock).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                List.copyOf(cart));
        orders.add(order);
        cart.clear();
        persist();
        return order;
    }

    /** Applies a real status transition; anything else is rejected. */
    public synchronized DemoOrder setStatus(String orderId, DemoStatus next) {
        for (int index = 0; index < orders.size(); index++) {
            DemoOrder order = orders.get(index);
            if (!order.id().equals(orderId)) {
                continue;
            }
            if (!order.status().canMoveTo(next)) {
                throw new DemoException(DemoException.Reason.NOT_ALLOWED);
            }
            DemoOrder updated = order.withStatus(next);
            orders.set(index, updated);
            persist();
            return updated;
        }
        throw new DemoException(DemoException.Reason.NOT_FOUND);
    }

    public synchronized Optional<DemoOrder> order(String orderId) {
        return orders.stream().filter(order -> order.id().equals(orderId)).findFirst();
    }

    public synchronized void reset() {
        orders.clear();
        cart.clear();
        persist();
    }

    private int nextToken(LocalDate date) {
        return orders.stream()
                .filter(order -> order.businessDate().equals(date))
                .mapToInt(DemoOrder::token)
                .max()
                .orElse(0) + 1;
    }

    // --- demo file ------------------------------------------------------------

    private void persist() {
        List<String> lines = new ArrayList<>();
        lines.add(HEADER);
        for (DemoLine line : cart) {
            lines.add(join("cart", line.itemId(), line.name(),
                    Long.toString(line.unitPaisa()), Integer.toString(line.quantity())));
        }
        for (DemoOrder order : orders) {
            lines.add(join("order", order.id(), order.sessionId(), order.businessDate().toString(),
                    Integer.toString(order.token()), order.orderNo(), order.payment().name(),
                    order.status().name(), order.createdAt()));
            for (DemoLine line : order.lines()) {
                lines.add(join("line", order.id(), line.itemId(), line.name(),
                        Long.toString(line.unitPaisa()), Integer.toString(line.quantity())));
            }
        }
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(temp, lines, StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException failure) {
            LOG.log(System.Logger.Level.WARNING, "could not save demo state to " + file, failure);
        }
        notifyChanged();
    }

    private void notifyChanged() {
        if (listeners.isEmpty()) {
            return;
        }
        for (Runnable listener : listeners) {
            Platform.runLater(listener);
        }
    }

    private void load() {
        if (!Files.exists(file)) {
            return;
        }
        Map<String, List<DemoLine>> linesByOrder = new LinkedHashMap<>();
        List<String[]> orderRows = new ArrayList<>();
        try {
            for (String raw : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (raw.isBlank() || raw.startsWith("#")) {
                    continue;
                }
                String[] fields = raw.split("\t", -1);
                switch (fields[0]) {
                    case "cart" -> cart.add(new DemoLine(
                            unescape(fields[1]), unescape(fields[2]),
                            Long.parseLong(fields[3]), Integer.parseInt(fields[4])));
                    case "order" -> orderRows.add(Arrays.copyOfRange(fields, 1, fields.length));
                    case "line" -> linesByOrder
                            .computeIfAbsent(fields[1], key -> new ArrayList<>())
                            .add(new DemoLine(unescape(fields[2]), unescape(fields[3]),
                                    Long.parseLong(fields[4]), Integer.parseInt(fields[5])));
                    default -> {
                        // Ignore lines written by a later demo format.
                    }
                }
            }
            for (String[] row : orderRows) {
                orders.add(new DemoOrder(
                        row[0], row[1], LocalDate.parse(row[2]), Integer.parseInt(row[3]),
                        unescape(row[4]), DemoPayment.valueOf(row[5]), DemoStatus.valueOf(row[6]),
                        row[7], List.copyOf(linesByOrder.getOrDefault(row[0], List.of()))));
            }
        } catch (IOException | RuntimeException failure) {
            LOG.log(System.Logger.Level.WARNING, "could not read demo state from " + file, failure);
            orders.clear();
            cart.clear();
        }
    }

    private static String join(String... fields) {
        return Arrays.stream(fields).map(DemoStore::escape).reduce((a, b) -> a + "\t" + b).orElse("");
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n");
    }

    private static String unescape(String value) {
        StringBuilder text = new StringBuilder(value.length());
        for (int index = 0; index < value.length(); index++) {
            char current = value.charAt(index);
            if (current != '\\' || index + 1 == value.length()) {
                text.append(current);
                continue;
            }
            char next = value.charAt(++index);
            text.append(switch (next) {
                case 't' -> '\t';
                case 'n' -> '\n';
                default -> next;
            });
        }
        return text.toString();
    }
}
