package com.talentflow_api.imports.service;

import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.parsing.SourceRecord;
import java.util.Set;

/**
 * Strategy for one source file type. Implementations are stateless Spring beans; per-run state lives in the
 * {@link ImportContext}. Rows are processed in source order inside one transaction.
 */
public interface ImportSourceHandler {

    ImportSourceType sourceType();

    /** Literal headers that must be present; the file is refused before any row is touched otherwise. */
    Set<String> requiredHeaders();

    /**
     * Imports one row idempotently. Throw {@link com.talentflow_api.imports.parsing.InvalidRowException} to reject
     * the row with a diagnostic.
     */
    RowOutcome importRow(SourceRecord record, ImportContext context);

    /** Cross-row post-processing (for example manager hierarchy) once every row has been seen. */
    default void complete(ImportContext context) {}
}
