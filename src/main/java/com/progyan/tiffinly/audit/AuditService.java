package com.progyan.tiffinly.audit;

/**
 * Transactional audit writer: a row is appended in the same transaction as the state
 * change it describes, and audit rows are never edited or deleted.
 */
public interface AuditService {

    void record(String entityType, String entityId, String action, String details);
}
