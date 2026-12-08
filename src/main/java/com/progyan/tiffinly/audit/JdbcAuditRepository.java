package com.progyan.tiffinly.audit;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** SQL for the append-only audit log. Package-private to the audit module. */
@Repository
class JdbcAuditRepository {

    private final JdbcTemplate jdbc;

    JdbcAuditRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    void insert(String id, String branchId, String entityType, String entityId, String action,
                String details, String actorId, String createdAt) {
        jdbc.update("INSERT INTO audit_logs"
                        + " (id, branch_id, entity_type, entity_id, action, details, actor_id, created_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                id, branchId, entityType, entityId, action, details, actorId, createdAt);
    }
}
