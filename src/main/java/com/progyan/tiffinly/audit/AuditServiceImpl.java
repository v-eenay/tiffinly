package com.progyan.tiffinly.audit;

import com.progyan.tiffinly.common.AppIdentity;
import com.progyan.tiffinly.common.Ids;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Appends one audit row for the seeded actor, joining the caller's transaction so a
 * failed state change leaves no audit behind.
 */
@Service
public class AuditServiceImpl implements AuditService {

    private final JdbcAuditRepository repository;
    private final AppIdentity identity;
    private final Clock clock;

    AuditServiceImpl(JdbcAuditRepository repository, AppIdentity identity, Clock clock) {
        this.repository = repository;
        this.identity = identity;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void record(String entityType, String entityId, String action, String details) {
        repository.insert(Ids.newId(), identity.branchId(), entityType, entityId, action, details,
                identity.actorId(),
                OffsetDateTime.now(clock).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
    }
}
