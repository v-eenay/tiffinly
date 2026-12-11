package com.progyan.tiffinly.ui.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.cash.CashSession;
import com.progyan.tiffinly.menu.Category;
import com.progyan.tiffinly.menu.MenuItem;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderCommand;
import com.progyan.tiffinly.orders.OrderException;
import com.progyan.tiffinly.orders.OrderLineRequest;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.PaymentStatus;
import com.progyan.tiffinly.payments.PaymentMethod;
import com.progyan.tiffinly.settings.PaymentMode;
import com.progyan.tiffinly.ui.PaymentChoice;
import com.progyan.tiffinly.ui.i18n.Strings;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.KeyEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * The POS screen: only available categories get a tab, an unavailable item stays
 * visible but disabled, the cart totals in paisa, and saving writes a real order and
 * its payment in one service call. A failed save keeps the cart.
 */
class PosViewTest {

    private static final Category SNACKS = new Category("c1", "Snacks", 0, true, false);
    private static final Category DRINKS = new Category("c2", "Drinks", 1, false, false);
    private static final MenuItem MOMO = new MenuItem("i1", "c1", "Veg Momo", 8000, 0, true, false);
    private static final MenuItem TEA = new MenuItem("i2", "c1", "Milk Tea", 3000, 1, false, false);
    private static final MenuItem COFFEE = new MenuItem("i3", "c1", "Coffee", 4000, 2, true, false);
    private static final CashSession SESSION = new CashSession("s1", LocalDate.of(2026, 12, 8),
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
    void theHeaderShowsTheBusinessDateTheSessionAndTheOperator() throws Exception {
        open();

        awaitFx("the context line loads", () -> view.lookup(".pos-context") != null
                && view.lookup(".pos-context").isVisible());

        onFxThread(() -> {
            String text = ((Label) view.lookup(".pos-context")).getText();
            assertTrue(text.contains("2026-12-08"), text);
            assertTrue(text.contains("09:15"), text);
            assertTrue(text.contains("Canteen Operator"), text);
        });
    }

    @Test
    void hidesTheTabOfAnUnavailableCategoryAndDisablesUnavailableItems() throws Exception {
        open();
        awaitFx("catalog loads", () -> view.lookupAll(".category-button").size() == 1);

        onFxThread(() -> {
            assertEquals("Snacks", ((javafx.scene.control.ToggleButton) view.lookup(".category-button")).getText(),
                    "only the available category gets a tab");
            assertEquals(List.of("Veg Momo", "Milk Tea", "Coffee"), itemNames());
            assertTrue(itemButton("Milk Tea").isDisabled(),
                    "an unavailable item stays visible but cannot be added");
            assertFalse(itemButton("Veg Momo").isDisabled());
        });
    }

    @Test
    void addsItemsToTheCartAndTotalsThem() throws Exception {
        open();
        awaitFx("catalog loads", () -> view.lookupAll(".item-button").size() == 3);

        onFxThread(() -> itemButton("Veg Momo").fire());
        onFxThread(() -> itemButton("Veg Momo").fire());

        onFxThread(() -> {
            assertEquals(1, view.lookupAll(".cart-line").size(), "the same item stays one line");
            assertEquals("2", ((Label) view.lookup(".qty-value")).getText());
            assertEquals("Rs 160.00", total().getText());
        });

        onFxThread(() -> quantityButton("\u2212").fire());

        onFxThread(() -> {
            assertEquals("1", ((Label) view.lookup(".qty-value")).getText());
            assertEquals("Rs 80.00", total().getText());
        });

        onFxThread(() -> strings.setLocale(Locale.forLanguageTag("ne")));

        onFxThread(() -> assertEquals("रू 80.00", total().getText(),
                "the total follows the language switch"));
    }

    @Test
    void savesARealOrderWithItsPaymentAndShowsTheToken() throws Exception {
        open();
        awaitFx("catalog loads", () -> view.lookupAll(".item-button").size() == 3);

        onFxThread(() -> itemButton("Veg Momo").fire());
        onFxThread(() -> saveButton().fire());

        awaitFx("token shown", () -> "001".equals(((Label) view.lookup(".token-value")).getText()));

        onFxThread(() -> {
            ArgumentCaptor<OrderCommand> command = ArgumentCaptor.forClass(OrderCommand.class);
            verify(orders).createOrder(command.capture());
            OrderLineRequest line = command.getValue().items().getFirst();
            assertEquals(1, command.getValue().items().size());
            assertEquals("i1", line.menuItemId());
            assertEquals(1, line.quantity());
            assertEquals(null, command.getValue().note());
            assertEquals(PaymentMethod.CASH, command.getValue().paymentMethod(),
                    "the chosen method travels with the order, in its transaction");
            assertEquals(null, command.getValue().paymentReference());

            assertEquals("001", ((Label) view.lookup(".token-value")).getText());
            assertTrue(((Node) view.lookup(".token-card")).isVisible(), "the token is shown after saving");
            assertEquals(0, view.lookupAll(".cart-line").size(), "the cart is cleared");
            assertEquals("Rs 0.00", total().getText());
        });
    }

    @Test
    void anUnpaidChoiceRecordsNoPayment() throws Exception {
        open();
        awaitFx("catalog loads", () -> view.lookupAll(".item-button").size() == 3);

        onFxThread(() -> view.selectPayment(PaymentChoice.UNPAID));
        onFxThread(() -> itemButton("Veg Momo").fire());
        onFxThread(() -> saveButton().fire());

        awaitFx("token shown", () -> "001".equals(((Label) view.lookup(".token-value")).getText()));

        onFxThread(() -> {
            ArgumentCaptor<OrderCommand> command = ArgumentCaptor.forClass(OrderCommand.class);
            verify(orders).createOrder(command.capture());
            assertEquals(null, command.getValue().paymentMethod(),
                    "the unpaid choice records no payment");
        });
    }

    @Test
    void aFailedSaveKeepsTheCartAndShowsAShortReason() throws Exception {
        open();
        awaitFx("catalog loads", () -> view.lookupAll(".item-button").size() == 3);
        when(orders.createOrder(any()))
                .thenThrow(new OrderException(OrderException.Reason.ZERO_TOTAL));

        onFxThread(() -> itemButton("Veg Momo").fire());
        onFxThread(() -> saveButton().fire());

        awaitFx("failure shown", () -> errorShown());

        onFxThread(() -> {
            assertEquals(1, view.lookupAll(".cart-line").size(), "the cart stays for a retry");
            assertEquals(strings.text("pos.error.save"), ((Label) view.lookup(".error-text")).getText());
            assertFalse(saveButton().isDisabled(), "the cashier can try again");
            assertFalse(((Label) view.lookup(".last-token")).isVisible(),
                    "a rolled-back save shows no token");
        });
    }

    @Test
    void digitsQuickAddAndThenBuildTheSelectedQuantity() throws Exception {
        open();
        awaitFx("catalog loads", () -> view.lookupAll(".item-button").size() == 3);

        onFxThread(() -> view.handleKey(digit("2", javafx.scene.input.KeyCode.DIGIT2)));

        onFxThread(() -> {
            assertEquals("Coffee", ((Label) view.lookup(".item-name")).getText(),
                    "with nothing selected, digits quick-add the available items in order");
            assertEquals("1", ((Label) view.lookup(".qty-value")).getText());
        });

        onFxThread(() -> view.lookup(".cart-line").getOnMouseClicked().handle(null));
        onFxThread(() -> view.handleKey(digit("5", javafx.scene.input.KeyCode.DIGIT5)));
        onFxThread(() -> view.handleKey(digit("0", javafx.scene.input.KeyCode.DIGIT0)));

        onFxThread(() -> assertEquals("50", ((Label) view.lookup(".qty-value")).getText(),
                "digits build the selected line's quantity"));

        onFxThread(() -> view.handleKey(new KeyEvent(
                KeyEvent.KEY_PRESSED, "", "", javafx.scene.input.KeyCode.BACK_SPACE,
                false, false, false, false)));

        onFxThread(() -> assertEquals("5", ((Label) view.lookup(".qty-value")).getText(),
                "backspace drops the last typed digit"));
    }

    @Test
    void aCatalogFailureShowsAPlainRetryMessage() throws Exception {
        MenuService menu = mock(MenuService.class);
        when(menu.categories(false)).thenThrow(new IllegalStateException("database is locked"));
        CashService cash = mock(CashService.class);
        when(cash.currentSession()).thenReturn(Optional.of(SESSION));

        PosView[] holder = new PosView[1];
        onFxThread(() -> {
            PosView screen = new PosView(new Strings(Locale.ENGLISH), menu, cash,
                    mock(OrderService.class), PaymentMode.CASH);
            new Scene(screen, 1024, 700).getStylesheets().add(
                    PosViewTest.class.getResource("/ui/app.css").toExternalForm());
            screen.applyCss();
            screen.layout();
            holder[0] = screen;
        });

        awaitFx("load failure hint", () -> holder[0].lookupAll(".hint").stream()
                .map(node -> ((Label) node).getText())
                .anyMatch("Could not load the menu. Try again."::equals));
    }

    private static KeyEvent digit(String text, javafx.scene.input.KeyCode code) {
        return new KeyEvent(KeyEvent.KEY_PRESSED, text, text, code, false, false, false, false);
    }

    private PosView view;
    private OrderService orders;
    private MenuService menu;
    private Strings strings;

    private void open() throws Exception {
        menu = mock(MenuService.class);
        when(menu.categories(false)).thenReturn(List.of(SNACKS, DRINKS));
        when(menu.items(false)).thenReturn(List.of(MOMO, TEA, COFFEE));

        CashService cash = mock(CashService.class);
        when(cash.currentSession()).thenReturn(Optional.of(SESSION));
        when(cash.operatorName()).thenReturn("Canteen Operator");

        orders = mock(OrderService.class);
        when(orders.createOrder(any())).thenReturn(savedOrder());
        strings = new Strings(Locale.ENGLISH);

        PosView[] holder = new PosView[1];
        onFxThread(() -> {
            PosView screen = new PosView(strings, menu, cash, orders, PaymentMode.CASH);
            // A scene installs the skins, so ScrollPane content joins the graph.
            new Scene(screen, 1024, 700).getStylesheets().add(
                    PosViewTest.class.getResource("/ui/app.css").toExternalForm());
            screen.applyCss();
            screen.layout();
            holder[0] = screen;
        });
        view = holder[0];
    }

    @Test
    void onShownReadsTheProductsAndCategoriesAgain() throws Exception {
        open();
        awaitFx("catalog loads", () -> view.lookupAll(".item-button").size() == 3);

        MenuItem chowmein = new MenuItem("i4", "c1", "Chowmein", 12000, 3, true, false);
        Category drinks = new Category("c2", "Drinks", 1, true, false);
        when(menu.items(false)).thenReturn(List.of(MOMO, TEA, COFFEE, chowmein));
        when(menu.categories(false)).thenReturn(List.of(SNACKS, drinks));

        onFxThread(view::onShown);

        awaitFx("the new product shows", () -> itemNames().contains("Chowmein"));
        onFxThread(() -> assertEquals(2, view.lookupAll(".category-button").size(),
                "a new category gets a tab on the next visit"));
    }

    @Test
    void onShownDropsAnItemThatLeftTheMenuAndKeepsTheOrder() throws Exception {
        open();
        awaitFx("catalog loads", () -> view.lookupAll(".item-button").size() == 3);
        onFxThread(() -> {
            itemButton("Veg Momo").fire();
            itemButton("Coffee").fire();
        });

        when(menu.items(false)).thenReturn(List.of(TEA, COFFEE));
        onFxThread(view::onShown);

        awaitFx("the gone item leaves the grid", () -> !itemNames().contains("Veg Momo"));
        onFxThread(() -> {
            assertEquals(1, view.lookupAll(".cart-line").size(),
                    "the item that left the menu leaves the cart");
            assertEquals("Rs 40.00", total().getText(), "the rest of the order stays");
            assertTrue(errorShown(), "the cashier is told that the order changed");
            assertEquals(strings.text("pos.cart.changed"),
                    ((Label) view.lookup(".error-text")).getText());
        });
    }

    private static Order savedOrder() {
        return new Order("o1", LocalDate.of(2026, 12, 8), 1, "ORD-20261208-00001",
                OrderStatus.PENDING, PaymentStatus.UNPAID, 8000, null, "s1",
                "2026-12-08T09:16:00+05:45", "2026-12-08T09:16:00+05:45",
                null, null, null, List.of());
    }

    private boolean errorShown() {
        Node node = view.lookup(".error-text");
        return node != null && node.isVisible();
    }

    private List<String> itemNames() {
        return view.lookupAll(".item-button").stream()
                .map(node -> ((Button) node).getText())
                .toList();
    }

    private Button itemButton(String name) {
        return view.lookupAll(".item-button").stream()
                .map(Button.class::cast)
                .filter(button -> name.equals(button.getText()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no item button: " + name));
    }

    private Button saveButton() {
        return (Button) view.lookup(".save-button");
    }

    private Label total() {
        Label total = (Label) view.lookup(".total-value");
        assertNotNull(total, "the total should be on screen");
        return total;
    }

    private Button quantityButton(String text) {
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
