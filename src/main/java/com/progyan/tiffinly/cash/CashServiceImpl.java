package com.progyan.tiffinly.cash;

import com.progyan.tiffinly.audit.AuditService;
import com.progyan.tiffinly.common.AppIdentity;
import com.progyan.tiffinly.common.BusinessDay;
import com.progyan.tiffinly.common.Ids;
import com.progyan.tiffinly.settings.SettingsService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cash-session rules: one open session per branch, expected cash from this session's
 * cash ledger only, and an immutable close.
 *
 * <p>Each operation is one short transaction, so the open row, the close calculation
 * and the audit entry either all land or none do. The business date is captured at
 * open and never recalculated; a session that outlives the cutoff keeps its date and
 * the close warns instead of rewriting it.
 */
@Service
public class CashServiceImpl implements CashService {

    private final JdbcCashRepository repository;
    private final AuditService audit;
    private final AppIdentity identity;
    private final SettingsService settings;
    private final Clock clock;

    CashServiceImpl(JdbcCashRepository repository, AuditService audit, AppIdentity identity,
                    SettingsService settings, Clock clock) {
        this.repository = repository;
        this.audit = audit;
        this.identity = identity;
        this.settings = settings;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CashSession> currentSession() {
        return repository.openSession(identity.branchId());
    }

    @Override
    @Transactional(readOnly = true)
    public String operatorName() {
        return repository.userName(identity.actorId());
    }

    @Override
    @Transactional
    public CashSession open(long openingFloatPaisa) {
        if (openingFloatPaisa < 0) {
            throw new CashException(CashException.Reason.FLOAT_INVALID);
        }
        String branchId = identity.branchId();
        if (repository.openSession(branchId).isPresent()) {
            throw new CashException(CashException.Reason.ALREADY_OPEN);
        }
        String id = Ids.newId();
        try {
            repository.insert(id, branchId, businessDate(), now(), identity.actorId(), openingFloatPaisa);
        } catch (DataAccessException constraint) {
            // The partial unique index is the backstop for the one-open rule; SQLite
            // reports the violation without a SQLState, so confirm by re-reading.
            if (repository.openSession(branchId).isPresent()) {
                throw new CashException(CashException.Reason.ALREADY_OPEN);
            }
            throw constraint;
        }
        audit.record("CASH_SESSION", id, "OPEN", "opening_float_paisa=" + openingFloatPaisa);
        return repository.session(id, branchId)
                .orElseThrow(() -> new IllegalStateException("the session just inserted is missing"));
    }

    @Override
    @Transactional(readOnly = true)
    public ClosePreview previewClose(String sessionId) {
        String branchId = identity.branchId();
        CashSession session = requireOpen(sessionId, branchId);
        return new ClosePreview(
                session.id(),
                expectedCash(session, branchId),
                repository.activeOrders(sessionId, branchId),
                !session.businessDate().equals(businessDate()));
    }

    @Override
    @Transactional
    public CashSession close(String sessionId, long countedCashPaisa, String note) {
        if (countedCashPaisa < 0) {
            throw new CashException(CashException.Reason.COUNT_INVALID);
        }
        String branchId = identity.branchId();
        CashSession session = requireOpen(sessionId, branchId);
        long expected = expectedCash(session, branchId);
        int closed = repository.close(sessionId, branchId, now(), identity.actorId(),
                expected, countedCashPaisa, countedCashPaisa - expected, note(note));
        if (closed == 0) {
            throw new CashException(CashException.Reason.ALREADY_CLOSED);
        }
        audit.record("CASH_SESSION", sessionId, "CLOSE",
                "expected_cash_paisa=" + expected + ",counted_cash_paisa=" + countedCashPaisa);
        return repository.session(sessionId, branchId)
                .orElseThrow(() -> new IllegalStateException("the session just closed is missing"));
    }

    private CashSession requireOpen(String sessionId, String branchId) {
        CashSession session = repository.session(sessionId, branchId)
                .orElseThrow(() -> new CashException(CashException.Reason.NOT_FOUND));
        if (!session.open()) {
            throw new CashException(CashException.Reason.ALREADY_CLOSED);
        }
        return session;
    }

    /** Signed on purpose: refunds of earlier sessions can outweigh the float. */
    private long expectedCash(CashSession session, String branchId) {
        return session.openingFloatPaisa()
                + repository.cashIn(session.id(), branchId)
                - repository.cashRefunded(session.id(), branchId);
    }

    private static String note(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim();
    }

    private LocalDate businessDate() {
        return BusinessDay.dateFor(LocalDateTime.now(clock), settings.current().businessDayCutoff());
    }

    private String now() {
        return OffsetDateTime.now(clock).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }
}
