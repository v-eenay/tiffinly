package com.progyan.tiffinly.orders;

import com.progyan.tiffinly.audit.AuditService;
import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.cash.CashSession;
import com.progyan.tiffinly.common.AppIdentity;
import com.progyan.tiffinly.common.Ids;
import com.progyan.tiffinly.menu.Category;
import com.progyan.tiffinly.menu.MenuItem;
import com.progyan.tiffinly.menu.MenuService;
import com.progyan.tiffinly.payments.PaymentLedger;
import com.progyan.tiffinly.tokens.TokenService;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataAccessException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Order rules: one open session, the session's captured business date, snapshotted
 * names and prices, a strict total, and the checked status machine.
 *
 * <p>Creation runs in one programmatic transaction. The token upsert is the first
 * write, so a failed save rolls the number back and the SQLite lock is taken before
 * the menu reads. A chosen payment is written through {@link PaymentLedger} before
 * that transaction commits, so the order and its payment are always both present or
 * both absent. The print job is written through {@link OrderPrintQueue} in the same
 * transaction, and only its after-commit wake reaches the printer. One retry is
 * allowed for a known-rolled-back {@code SQLITE_BUSY}, as
 * {@code wiki/service-flows.md} requires.
 */
@Service
public class OrderServiceImpl implements OrderService {

    private final JdbcOrderRepository repository;
    private final PaymentLedger paymentLedger;
    private final OrderPrintQueue printQueue;
    private final TokenService tokens;
    private final MenuService menu;
    private final CashService cash;
    private final AuditService audit;
    private final AppIdentity identity;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactions;

    OrderServiceImpl(JdbcOrderRepository repository, PaymentLedger paymentLedger,
                     OrderPrintQueue printQueue, TokenService tokens, MenuService menu,
                     CashService cash, AuditService audit, AppIdentity identity, Clock clock,
                     ApplicationEventPublisher events,
                     PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.paymentLedger = paymentLedger;
        this.printQueue = printQueue;
        this.tokens = tokens;
        this.menu = menu;
        this.cash = cash;
        this.audit = audit;
        this.identity = identity;
        this.clock = clock;
        this.events = events;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public Order createOrder(OrderCommand command) {
        if (command == null || command.items().isEmpty()) {
            throw new OrderException(OrderException.Reason.EMPTY_ORDER);
        }
        requireShape(command.items());
        String branchId = identity.branchId();
        // The date comes from the open session, never from a fresh calculation, so an
        // order recorded after the cutoff stays with the session it belongs to.
        CashSession session = cash.currentSession()
                .orElseThrow(() -> new OrderException(OrderException.Reason.SESSION_REQUIRED));
        return withBusyRetry(() -> transactions.execute(status ->
                writeOrder(branchId, session, command)));
    }

    @Override
    @Transactional(readOnly = true)
    public Order order(String orderId) {
        return withLines(repository.find(orderId, identity.branchId())
                .orElseThrow(() -> new OrderException(OrderException.Reason.NOT_FOUND)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> activeOrders() {
        return repository.active(identity.branchId()).stream().map(this::withLines).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderStatusHistory> history(String orderId) {
        requireOrder(orderId);
        return repository.history(orderId);
    }

    @Override
    @Transactional
    public Order changeStatus(String orderId, OrderStatus expectedStatus, OrderStatus nextStatus,
                              String reason, boolean unpaidCompletionConfirmed) {
        if (expectedStatus == null || nextStatus == null) {
            throw new OrderException(OrderException.Reason.ILLEGAL_TRANSITION);
        }
        String branchId = identity.branchId();
        Order current = repository.find(orderId, branchId)
                .orElseThrow(() -> new OrderException(OrderException.Reason.NOT_FOUND));
        if (current.status() != expectedStatus) {
            throw new OrderException(OrderException.Reason.STALE_STATUS);
        }
        if (!expectedStatus.canMoveTo(nextStatus)) {
            throw new OrderException(OrderException.Reason.ILLEGAL_TRANSITION);
        }
        String cleaned = reason == null || reason.isBlank() ? null : reason.trim();
        if (nextStatus == OrderStatus.CANCELLED && cleaned == null) {
            throw new OrderException(OrderException.Reason.REASON_REQUIRED);
        }
        if (nextStatus == OrderStatus.COMPLETED
                && current.paymentStatus() == PaymentStatus.UNPAID
                && !unpaidCompletionConfirmed) {
            throw new OrderException(OrderException.Reason.UNPAID_CONFIRM_REQUIRED);
        }

        String now = now();
        int updated = repository.updateStatus(orderId, branchId, expectedStatus, nextStatus,
                now, cleaned);
        if (updated == 0) {
            throw new OrderException(OrderException.Reason.STALE_STATUS);
        }
        repository.insertHistory(Ids.newId(), orderId, expectedStatus, nextStatus, cleaned,
                identity.actorId(), now);
        if (nextStatus == OrderStatus.CANCELLED) {
            audit.record("ORDER", orderId, "CANCEL", cleaned);
        }
        if (nextStatus == OrderStatus.COMPLETED
                && current.paymentStatus() == PaymentStatus.UNPAID) {
            audit.record("ORDER", orderId, "COMPLETE_UNPAID",
                    "total_paisa=" + current.totalPaisa());
        }
        // Published in the transaction; listeners run only after a successful commit,
        // so a rejected or rolled-back change never reaches the board or the speaker.
        events.publishEvent(new OrderStatusChanged(orderId, current.tokenNo(),
                current.orderNo(), expectedStatus, nextStatus));
        return withLines(repository.find(orderId, branchId)
                .orElseThrow(() -> new IllegalStateException("the order just updated is missing")));
    }

    private Order writeOrder(String branchId, CashSession expectedSession, OrderCommand command) {
        String now = now();
        // First write: the counter. Any later rejection rolls it back with the order.
        int token = tokens.nextToken(branchId, expectedSession.businessDate());

        CashSession open = cash.currentSession()
                .orElseThrow(() -> new OrderException(OrderException.Reason.SESSION_REQUIRED));
        if (!open.open() || !open.id().equals(expectedSession.id())) {
            throw new OrderException(OrderException.Reason.SESSION_REQUIRED);
        }

        Map<String, MenuItem> items = menu.items(false).stream()
                .collect(Collectors.toMap(MenuItem::id, Function.identity()));
        Map<String, Category> categories = menu.categories(false).stream()
                .collect(Collectors.toMap(Category::id, Function.identity()));

        List<OrderLine> lines = new ArrayList<>();
        long total = 0;
        for (OrderLineRequest request : command.items()) {
            MenuItem item = items.get(request.menuItemId());
            if (item == null) {
                throw new OrderException(OrderException.Reason.ITEM_NOT_FOUND);
            }
            Category category = categories.get(item.categoryId());
            if (!item.available() || category == null || !category.available()) {
                throw new OrderException(OrderException.Reason.ITEM_UNAVAILABLE);
            }
            long lineTotal = lineTotal(item, request.quantity());
            total = addTotal(total, lineTotal);
            lines.add(new OrderLine(Ids.newId(), item.id(), item.name(), item.pricePaisa(),
                    request.quantity(), lineTotal));
        }
        // Decided 2026-12-09: no free orders.
        if (total <= 0) {
            throw new OrderException(OrderException.Reason.ZERO_TOTAL);
        }

        String orderId = Ids.newId();
        repository.insertOrder(orderId, branchId, expectedSession.businessDate(), token,
                orderNo(expectedSession, token), OrderStatus.PENDING, PaymentStatus.UNPAID,
                total, command.note(), expectedSession.id(), identity.actorId(), now);
        for (OrderLine line : lines) {
            repository.insertLine(line.id(), orderId, line.menuItemId(), line.itemName(),
                    line.unitPricePaisa(), line.quantity(), line.lineTotalPaisa());
        }
        repository.insertHistory(Ids.newId(), orderId, null, OrderStatus.PENDING, null,
                identity.actorId(), now);
        if (command.paymentMethod() != null) {
            // Same transaction as the order: a failed payment leaves no saved order.
            if (repository.markPaid(orderId, branchId, PaymentStatus.UNPAID, now) == 0) {
                throw new IllegalStateException("the order just inserted is missing");
            }
            paymentLedger.record(orderId, total, command.paymentMethod(),
                    command.paymentReference(), expectedSession.id());
        }
        // Same transaction as the order: the worker never sees an order without its job,
        // and the wake happens only after commit.
        printQueue.enqueueForOrder(orderId);
        return withLines(repository.find(orderId, branchId)
                .orElseThrow(() -> new IllegalStateException("the order just inserted is missing")));
    }

    private static void requireShape(List<OrderLineRequest> items) {
        for (OrderLineRequest item : items) {
            if (item == null || item.menuItemId() == null || item.menuItemId().isBlank()) {
                throw new OrderException(OrderException.Reason.ITEM_NOT_FOUND);
            }
            if (item.quantity() <= 0) {
                throw new OrderException(OrderException.Reason.QUANTITY_INVALID);
            }
        }
    }

    private Order requireOrder(String orderId) {
        return repository.find(orderId, identity.branchId())
                .orElseThrow(() -> new OrderException(OrderException.Reason.NOT_FOUND));
    }

    private Order withLines(Order order) {
        return new Order(order.id(), order.businessDate(), order.tokenNo(), order.orderNo(),
                order.status(), order.paymentStatus(), order.totalPaisa(), order.note(),
                order.cashSessionId(), order.createdAt(), order.updatedAt(), order.readyAt(),
                order.completedAt(), order.cancelReason(), repository.lines(order.id()));
    }

    private static long lineTotal(MenuItem item, int quantity) {
        try {
            return Math.multiplyExact(item.pricePaisa(), (long) quantity);
        } catch (ArithmeticException overflow) {
            throw new OrderException(OrderException.Reason.TOTAL_OVERFLOW);
        }
    }

    private static long addTotal(long total, long lineTotal) {
        try {
            return Math.addExact(total, lineTotal);
        } catch (ArithmeticException overflow) {
            throw new OrderException(OrderException.Reason.TOTAL_OVERFLOW);
        }
    }

    /** At least five sequence digits, as {@code wiki/domain.md} requires. */
    private static String orderNo(CashSession session, int token) {
        String date = session.businessDate().format(DateTimeFormatter.BASIC_ISO_DATE);
        return "ORD-%s-%05d".formatted(date, token);
    }

    /**
     * One retry for a known-rolled-back busy failure. The transaction template has
     * already rolled back, so the whole operation can run again safely.
     */
    private <T> T withBusyRetry(java.util.function.Supplier<T> work) {
        try {
            return transactions.execute(status -> work.get());
        } catch (RuntimeException failure) {
            if (!busy(failure)) {
                throw failure;
            }
            return transactions.execute(status -> work.get());
        }
    }

    private static boolean busy(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            String message = cause.getMessage();
            if (message == null) {
                continue;
            }
            String lower = message.toLowerCase(Locale.ROOT);
            if (lower.contains("sqlite_busy") || lower.contains("database is locked")) {
                return true;
            }
            if (cause instanceof DataAccessException && lower.contains("busy")) {
                return true;
            }
        }
        return false;
    }

    private String now() {
        return OffsetDateTime.now(clock).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }
}
