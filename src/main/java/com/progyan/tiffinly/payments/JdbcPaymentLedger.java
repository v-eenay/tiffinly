package com.progyan.tiffinly.payments;

import com.progyan.tiffinly.audit.AuditService;
import com.progyan.tiffinly.common.AppIdentity;
import com.progyan.tiffinly.common.Ids;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Service;

/**
 * The single writer of payment rows. It joins the caller's transaction and appends the
 * payment audit in that same transaction.
 */
@Service
public class JdbcPaymentLedger implements PaymentLedger {

    private final JdbcPaymentRepository repository;
    private final AuditService audit;
    private final AppIdentity identity;
    private final Clock clock;

    JdbcPaymentLedger(JdbcPaymentRepository repository, AuditService audit,
                      AppIdentity identity, Clock clock) {
        this.repository = repository;
        this.audit = audit;
        this.identity = identity;
        this.clock = clock;
    }

    @Override
    public Payment record(String orderId, long amountPaisa, PaymentMethod method,
                          String reference, String sessionId) {
        String now = OffsetDateTime.now(clock).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        String id = Ids.newId();
        repository.insertPayment(id, orderId, sessionId, method, amountPaisa, reference,
                identity.actorId(), now);
        audit.record("PAYMENT", id, "RECORD",
                "order_id=" + orderId + ",method=" + method + ",amount_paisa=" + amountPaisa
                        + ",session_id=" + sessionId);
        return repository.payment(id, identity.branchId())
                .orElseThrow(() -> new IllegalStateException("the payment just inserted is missing"));
    }
}
