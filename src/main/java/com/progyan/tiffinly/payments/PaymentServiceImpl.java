package com.progyan.tiffinly.payments;

import com.progyan.tiffinly.audit.AuditService;
import com.progyan.tiffinly.cash.CashService;
import com.progyan.tiffinly.cash.CashSession;
import com.progyan.tiffinly.common.AppIdentity;
import com.progyan.tiffinly.common.Ids;
import com.progyan.tiffinly.orders.Order;
import com.progyan.tiffinly.orders.OrderException;
import com.progyan.tiffinly.orders.OrderService;
import com.progyan.tiffinly.orders.OrderStatus;
import com.progyan.tiffinly.orders.PaymentStatus;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Payment and refund rules: full amounts taken from the saved order, an open session
 * for every write, append-only rows and a guarded cached status in the same
 * transaction.
 *
 * <p>Each write runs in one programmatic transaction. The guarded {@code UPDATE} of
 * {@code orders.payment_status} is the first statement, so SQLite takes the write lock
 * before any read and two concurrent attempts cannot both succeed: the loser matches no
 * row and is rejected as a status conflict. A writer that finds the lock held waits on
 * the busy timeout, because the transaction never upgrades a read lock to a write lock.
 * The session and the order are read after that write, while the write lock is held, so
 * a session cannot close between the check and the ledger row. One retry is allowed for
 * a known-rolled-back SQLite busy error; a second busy failure becomes a clear error.
 */
@Service
public class PaymentServiceImpl implements PaymentService {

    private final JdbcPaymentRepository repository;
    private final PaymentLedger ledger;
    private final OrderService orders;
    private final CashService cash;
    private final AuditService audit;
    private final AppIdentity identity;
    private final Clock clock;
    private final TransactionTemplate transactions;

    PaymentServiceImpl(JdbcPaymentRepository repository, PaymentLedger ledger,
                       OrderService orders, CashService cash, AuditService audit,
                       AppIdentity identity, Clock clock,
                       PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.ledger = ledger;
        this.orders = orders;
        this.cash = cash;
        this.audit = audit;
        this.identity = identity;
        this.clock = clock;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public Payment pay(String orderId, PaymentMethod method, String reference) {
        if (method == null) {
            throw new PaymentException(PaymentException.Reason.METHOD_REQUIRED);
        }
        String branchId = identity.branchId();
        String cleaned = reference == null || reference.isBlank() ? null : reference.trim();
        return withBusyRetry(() -> writePayment(branchId, orderId, method, cleaned));
    }

    @Override
    public Refund refund(String orderId, String reason) {
        String cleaned = reason == null || reason.isBlank() ? null : reason.trim();
        if (cleaned == null) {
            throw new PaymentException(PaymentException.Reason.REASON_REQUIRED);
        }
        String branchId = identity.branchId();
        return withBusyRetry(() -> writeRefund(branchId, orderId, cleaned));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Payment> activePayment(String orderId) {
        return repository.activePayment(orderId, identity.branchId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<Payment> payments(String orderId) {
        return repository.payments(orderId, identity.branchId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<Refund> refunds(String orderId) {
        return repository.refunds(orderId, identity.branchId());
    }

    private Payment writePayment(String branchId, String orderId, PaymentMethod method,
                                 String reference) {
        String now = now();
        // The guarded write is the first statement of the transaction: SQLite takes the
        // write lock before any read, so a concurrent writer waits on the busy timeout
        // instead of failing a read-to-write upgrade at once.
        if (repository.markPaid(orderId, branchId, now) == 0) {
            throw paymentRejection(orderId);
        }
        // The write lock is held, so the session cannot close and the order cannot move
        // between these checks and the ledger row.
        CashSession session = requireOpenSession();
        Order order = requireOrder(orderId);
        // The amount is the saved total, never a caller-supplied number.
        return ledger.record(orderId, order.totalPaisa(), method, reference, session.id());
    }

    private PaymentException paymentRejection(String orderId) {
        Order order = requireOrder(orderId);
        if (order.status() == OrderStatus.CANCELLED) {
            return new PaymentException(PaymentException.Reason.ORDER_CANCELLED);
        }
        if (order.paymentStatus() == PaymentStatus.PAID) {
            return new PaymentException(PaymentException.Reason.ALREADY_PAID);
        }
        return new PaymentException(PaymentException.Reason.STATUS_CONFLICT);
    }

    private Refund writeRefund(String branchId, String orderId, String reason) {
        String now = now();
        // Write first for the same reason as a payment: no read-to-write upgrade.
        if (repository.markRefunded(orderId, branchId, now) == 0) {
            throw refundRejection(orderId);
        }
        CashSession session = requireOpenSession();
        Payment active = repository.activePayment(orderId, branchId)
                .orElseThrow(() -> new PaymentException(
                        PaymentException.Reason.ACTIVE_PAYMENT_MISSING));
        String id = Ids.newId();
        repository.insertRefund(id, active.id(), orderId, session.id(), active.method(),
                active.amountPaisa(), reason, identity.actorId(), now);
        audit.record("REFUND", id, "RECORD",
                "order_id=" + orderId + ",payment_id=" + active.id() + ",method="
                        + active.method() + ",amount_paisa=" + active.amountPaisa()
                        + ",session_id=" + session.id());
        return repository.refund(id, branchId)
                .orElseThrow(() -> new IllegalStateException("the refund just inserted is missing"));
    }

    private PaymentException refundRejection(String orderId) {
        Order order = requireOrder(orderId);
        if (order.paymentStatus() != PaymentStatus.PAID) {
            return new PaymentException(PaymentException.Reason.NOT_PAID);
        }
        return new PaymentException(PaymentException.Reason.STATUS_CONFLICT);
    }

    private CashSession requireOpenSession() {
        return cash.currentSession()
                .filter(CashSession::open)
                .orElseThrow(() -> new PaymentException(PaymentException.Reason.SESSION_REQUIRED));
    }

    private Order requireOrder(String orderId) {
        try {
            return orders.order(orderId);
        } catch (OrderException missing) {
            if (missing.reason() == OrderException.Reason.NOT_FOUND) {
                throw new PaymentException(PaymentException.Reason.ORDER_NOT_FOUND);
            }
            throw missing;
        }
    }

    /** One retry for a known-rolled-back busy failure; the transaction has rolled back. */
    private <T> T withBusyRetry(java.util.function.Supplier<T> work) {
        try {
            return transactions.execute(status -> work.get());
        } catch (RuntimeException failure) {
            if (!busy(failure)) {
                throw failure;
            }
            try {
                return transactions.execute(status -> work.get());
            } catch (RuntimeException second) {
                if (second instanceof PaymentException rejected) {
                    throw rejected;
                }
                if (busy(second)) {
                    throw new PaymentException(PaymentException.Reason.BUSY);
                }
                throw second;
            }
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
