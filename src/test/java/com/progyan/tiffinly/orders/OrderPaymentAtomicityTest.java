package com.progyan.tiffinly.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.payments.PaymentLedger;
import com.progyan.tiffinly.payments.PaymentMethod;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * The save is one transaction: when the payment write fails, the order, its items,
 * history, token and audit rows all roll back.
 */
@SpringBootTest
class OrderPaymentAtomicityTest {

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
    JdbcTemplate jdbc;

    @MockitoBean
    PaymentLedger ledger;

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
    }

    @Test
    void aFailedPaymentRollsBackTheWholeSave() {
        when(ledger.record(anyString(), anyLong(), any(), any(), anyString()))
                .thenThrow(new IllegalStateException("the ledger refused the row"));

        assertThatThrownBy(() -> orders.createOrder(new OrderCommand(
                List.of(new OrderLineRequest(momo, 1)), null, PaymentMethod.CASH, null)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(count("SELECT COUNT(*) FROM orders")).isZero();
        assertThat(count("SELECT COUNT(*) FROM order_items")).isZero();
        assertThat(count("SELECT COUNT(*) FROM order_status_history")).isZero();
        assertThat(count("SELECT COUNT(*) FROM payments")).isZero();
        assertThat(count("SELECT COUNT(*) FROM print_jobs")).isZero();
        assertThat(count("SELECT COALESCE(MAX(last_seq), 0) FROM daily_tokens")).isZero();
        assertThat(count("SELECT COUNT(*) FROM audit_logs"
                + " WHERE entity_type IN ('ORDER', 'PAYMENT')")).isZero();

        // The rolled-back token is free again once the payment write succeeds.
        Order order = orders.createOrder(new OrderCommand(
                List.of(new OrderLineRequest(momo, 1)), null, null, null));
        assertThat(order.tokenNo()).isOne();
    }

    private int count(String sql) {
        Integer value = jdbc.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }

    private static Path tempDirectory() {
        try {
            return Files.createDirectories(
                    Path.of("target", "order-atomicity-test", UUID.randomUUID().toString()));
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
