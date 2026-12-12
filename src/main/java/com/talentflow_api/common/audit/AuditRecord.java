package com.talentflow_api.common.audit;

import java.util.Map;

/**
 * Immutable description of something that must remain in the audit trail.
 * Recalculation may refresh derived results; it must not rewrite these records.
 */
public record AuditRecord(
        String eventType,
        String entityType,
        String entityId,
        String actorRole,
        Map<String, Object> beforeState,
        Map<String, Object> afterState,
        String sourceFile,
        Integer sourceRow,
        String message) {}
