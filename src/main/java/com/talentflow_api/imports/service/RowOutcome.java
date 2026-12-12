package com.talentflow_api.imports.service;

import com.talentflow_api.imports.domain.ImportDisposition;
import com.talentflow_api.imports.domain.LearningActivity;

/** Result of importing one source row. */
public record RowOutcome(
        ImportDisposition disposition, ImportDiagnosticCode code, String message, LearningActivity activity) {

    public static RowOutcome imported(String message) {
        return new RowOutcome(ImportDisposition.IMPORTED, null, message, null);
    }

    public static RowOutcome imported(String message, LearningActivity activity) {
        return new RowOutcome(ImportDisposition.IMPORTED, null, message, activity);
    }

    public static RowOutcome importedWithWarning(ImportDiagnosticCode code, String message, LearningActivity activity) {
        return new RowOutcome(ImportDisposition.IMPORTED, code, message, activity);
    }

    public static RowOutcome duplicate(ImportDiagnosticCode code, String message, LearningActivity activity) {
        return new RowOutcome(ImportDisposition.DUPLICATE, code, message, activity);
    }

    public static RowOutcome unchanged(String what) {
        return duplicate(ImportDiagnosticCode.DUPLICATE_SKIPPED, what + " already up to date", null);
    }

    public static RowOutcome unmatched(String message, LearningActivity activity) {
        return new RowOutcome(ImportDisposition.UNMATCHED, ImportDiagnosticCode.UNMATCHED_EMAIL, message, activity);
    }

    public static RowOutcome ambiguous(String message, LearningActivity activity) {
        return new RowOutcome(ImportDisposition.AMBIGUOUS, ImportDiagnosticCode.AMBIGUOUS_EMAIL, message, activity);
    }

    public static RowOutcome rejected(ImportDiagnosticCode code, String message) {
        return new RowOutcome(ImportDisposition.REJECTED, code, message, null);
    }

    /** Applies a post-processing warning (for example manager resolution) without hiding an existing error. */
    public RowOutcome withWarning(ImportDiagnosticCode warning, String warningMessage, boolean dataChanged) {
        ImportDisposition resolvedDisposition =
                dataChanged && disposition == ImportDisposition.DUPLICATE ? ImportDisposition.IMPORTED : disposition;
        boolean replaceCode =
                code == null || code.severity().ordinal() < warning.severity().ordinal();
        String combined = message == null ? warningMessage : message + "; " + warningMessage;
        return new RowOutcome(resolvedDisposition, replaceCode ? warning : code, combined, activity);
    }

    public RowOutcome markChanged() {
        if (disposition != ImportDisposition.DUPLICATE) {
            return this;
        }
        return new RowOutcome(ImportDisposition.IMPORTED, null, "updated by post-processing", activity);
    }
}
