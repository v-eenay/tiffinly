package com.progyan.tiffinly.hardware.audio;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderCommand;
import com.progyan.tiffinly.orders.OrderLineRequest;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.OrderStatusChanged;
import com.progyan.tiffinly.settings.ReceiptMode;
import com.progyan.tiffinly.ui.board.CustomerBoardState;
import com.progyan.tiffinly.settings.SettingsService;
import com.progyan.tiffinly.settings.SettingsSnapshot;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * The automatic announcement: a committed move to READY queues the token when the
 * setting is on, and nothing is spoken when it is off. A rejected change or a
 * rollback never reaches the speaker.
 */
@SpringBootTest
class OrderReadyAnnouncerTest {

    private static final Path DATA_DIR = tempDirectory();

    @DynamicPropertySource
    static void dataDirectory(DynamicPropertyRegistry registry) {
        registry.add("tiffinly.data-dir", DATA_DIR::toString);
    }

    @Autowired
    OrderService orders;

    @Autowired
    CashService cash;

    @Autowired
    MenuService menu;

    @Autowired
    SettingsService settings;

    @Autowired
    AnnouncementService announcements;

    @Autowired
    CustomerBoardState board;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    AnnouncementGateway gateway;

    private String momo;

    @BeforeEach
    void reset() {
        jdbc.update("DELETE FROM refunds");
        jdbc.update("DELETE FROM payments");
        jdbc.update("DELETE FROM print_jobs");
        jdbc.update("DELETE FROM order_status_history");
        jdbc.update("DELETE FROM order_items");
        jdbc.update("DELETE FROM orders");
        jdbc.update("DELETE FROM daily_tokens");
        jdbc.update("DELETE FROM cash_sessions");
        jdbc.update("DELETE FROM audit_logs");
        jdbc.update("DELETE FROM menu_items");
        jdbc.update("DELETE FROM categories");

        String snacks = menu.createCategory("Snacks");
        momo = menu.createItem(snacks, "Momo", 8000);
        cash.open(10000);
        announce(true);
        announcements.start();
        // The board bean is shared by both tests; start each one from an empty set.
        board.seed(board.revision(), List.of());
    }

    @AfterEach
    void stopWorker() {
        announcements.stop();
    }

    @Test
    void aCommittedReadyMoveSpeaksTheToken() throws Exception {
        Order order = save();

        orders.changeStatus(order.id(), OrderStatus.PENDING, OrderStatus.READY, null, false);

        verify(gateway, timeout(3000)).speak("Token number 0 0 1 is ready.");
        // The same committed event reaches the customer board.
        org.assertj.core.api.Assertions.assertThat(board.visible(OrderStatus.READY, 10))
                .extracting(CustomerBoardState.Token::tokenNo)
                .contains(1);

        // The order is unpaid, so completion carries the operator confirmation.
        orders.changeStatus(order.id(), OrderStatus.READY, OrderStatus.COMPLETED, null, true);
        org.assertj.core.api.Assertions.assertThat(board.isEmpty()).isTrue();
    }

    @Test
    void theSettingOffKeepsTheSpeakerSilent() throws Exception {
        announce(false);
        Order order = save();

        orders.changeStatus(order.id(), OrderStatus.PENDING, OrderStatus.PREPARING, null, false);
        orders.changeStatus(order.id(), OrderStatus.PREPARING, OrderStatus.READY, null, false);

        verify(gateway, after(700).never()).speak(anyString());
    }

    @Test
    void aSpeakerFailureDoesNotReachTheCaller() throws Exception {
        Order order = save();
        AnnouncementService failing = mock(AnnouncementService.class);
        doThrow(new IllegalStateException("speaker gone")).when(failing).announce(anyInt());
        OrderReadyAnnouncer announcer = new OrderReadyAnnouncer(failing, settings);

        // The change is committed; the listener must swallow its own failure.
        assertThatCode(() -> announcer.onStatusChanged(new OrderStatusChanged(
                order.id(), order.tokenNo(), order.orderNo(),
                OrderStatus.PENDING, OrderStatus.READY))).doesNotThrowAnyException();
    }

    private Order save() {
        return orders.createOrder(new OrderCommand(
                List.of(new OrderLineRequest(momo, 1)), null, null, null));
    }

    private void announce(boolean auto) {
        SettingsSnapshot current = settings.current();
        settings.save(new SettingsSnapshot(current.businessName(), current.businessDayCutoff(),
                current.receiptMode() == null ? ReceiptMode.DETAILED : current.receiptMode(),
                current.receiptFooter(), current.defaultPaymentMode(), current.printAuto(),
                auto, current.displayMaxTokens(), current.displayScreenIndex(),
                current.backupDir(), current.backupKeep()));
    }

    private static Path tempDirectory() {
        try {
            return Files.createDirectories(
                    Path.of("target", "ready-announcer-test", UUID.randomUUID().toString()));
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
