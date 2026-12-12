package com.talentflow_api.imports.service;

import com.talentflow_api.imports.domain.ImportBatch;
import com.talentflow_api.imports.domain.ImportBatchStatus;
import com.talentflow_api.imports.domain.ImportSourceType;
import java.time.Instant;
import java.util.UUID;

/** Batch header returned by upload and list endpoints. */
public record ImportBatchSummary(
        UUID id,
        ImportSourceType sourceType,
        String fileName,
        String contentSha256,
        String periodLabel,
        ImportBatchStatus status,
        int rowCount,
        int importedCount,
        int diagnosticCount,
        String importedBy,
        Instant startedAt,
        Instant finishedAt) {

    public static ImportBatchSummary from(ImportBatch batch) {
        return new ImportBatchSummary(
                batch.getId(),
                batch.getSourceType(),
                batch.getFileName(),
                batch.getContentSha256(),
                batch.getPeriodLabel(),
                batch.getStatus(),
                batch.getRowCount(),
                batch.getImportedCount(),
                batch.getDiagnosticCount(),
                batch.getImportedBy(),
                batch.getStartedAt(),
                batch.getFinishedAt());
    }
}
