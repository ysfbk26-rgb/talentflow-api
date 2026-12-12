package com.talentflow_api.imports.service;

/** Row-level diagnostic codes stored on {@code import_rows.diagnostic_code}. */
public enum ImportDiagnosticCode {
    DUPLICATE_SKIPPED(DiagnosticSeverity.INFO),
    DUPLICATE_IN_FILE(DiagnosticSeverity.INFO),
    COURSE_NOT_IN_CATALOGUE(DiagnosticSeverity.WARNING),
    REQUEST_NOT_FOUND(DiagnosticSeverity.WARNING),
    UNKNOWN_BUSINESS_UNIT(DiagnosticSeverity.WARNING),
    MANAGER_UNRESOLVED(DiagnosticSeverity.WARNING),
    MANAGER_SELF_REFERENCE(DiagnosticSeverity.WARNING),
    MANAGER_CYCLE(DiagnosticSeverity.WARNING),
    EMAIL_ALIAS_CONFLICT(DiagnosticSeverity.WARNING),
    INVALID_ROW(DiagnosticSeverity.ERROR),
    OUT_OF_RANGE(DiagnosticSeverity.ERROR),
    UNMATCHED_EMAIL(DiagnosticSeverity.ERROR),
    AMBIGUOUS_EMAIL(DiagnosticSeverity.ERROR),
    UNKNOWN_COURSE(DiagnosticSeverity.ERROR),
    UNKNOWN_LEARNING_PATH(DiagnosticSeverity.ERROR),
    UNKNOWN_PROVIDER(DiagnosticSeverity.ERROR),
    ACCESS_CONFLICT(DiagnosticSeverity.ERROR);

    private final DiagnosticSeverity severity;

    ImportDiagnosticCode(DiagnosticSeverity severity) {
        this.severity = severity;
    }

    public DiagnosticSeverity severity() {
        return severity;
    }

    public static DiagnosticSeverity severityOf(String code) {
        if (code == null) {
            return null;
        }
        try {
            return valueOf(code).severity();
        } catch (IllegalArgumentException exception) {
            return DiagnosticSeverity.WARNING;
        }
    }
}
