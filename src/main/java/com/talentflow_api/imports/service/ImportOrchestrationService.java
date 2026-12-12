package com.talentflow_api.imports.service;

import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.imports.domain.ImportBatch;
import com.talentflow_api.imports.domain.ImportBatchStatus;
import com.talentflow_api.imports.domain.ImportDisposition;
import com.talentflow_api.imports.domain.ImportRow;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.parsing.ImportFormatException;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.parsing.TabularData;
import com.talentflow_api.imports.parsing.TabularFileReader;
import com.talentflow_api.imports.repository.ImportBatchRepository;
import com.talentflow_api.imports.repository.ImportRowRepository;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * Runs one uploaded file through its {@link ImportSourceHandler}: header validation, row-by-row idempotent import,
 * cross-row completion, and an {@link ImportRow} log entry (with diagnostic) for every source row.
 *
 * <p>The batch header is committed first so a failed run stays traceable; row processing runs in its own
 * transaction and either commits completely or marks the batch FAILED.
 */
@Service
public class ImportOrchestrationService {

    private static final Logger log = LoggerFactory.getLogger(ImportOrchestrationService.class);

    private final Map<ImportSourceType, ImportSourceHandler> handlers;
    private final ImportBatchRepository batchRepository;
    private final ImportRowRepository rowRepository;
    private final TransactionTemplate transactionTemplate;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public ImportOrchestrationService(
            List<ImportSourceHandler> handlers,
            ImportBatchRepository batchRepository,
            ImportRowRepository rowRepository,
            TransactionTemplate transactionTemplate,
            ApplicationEventPublisher eventPublisher,
            ObjectMapper objectMapper,
            Clock clock) {
        this.handlers = new EnumMap<>(ImportSourceType.class);
        for (ImportSourceHandler handler : handlers) {
            ImportSourceHandler previous = this.handlers.put(handler.sourceType(), handler);
            if (previous != null) {
                throw new IllegalStateException("Two import handlers registered for " + handler.sourceType());
            }
        }
        this.batchRepository = batchRepository;
        this.rowRepository = rowRepository;
        this.transactionTemplate = transactionTemplate;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public Set<ImportSourceType> supportedSourceTypes() {
        return new TreeSet<>(handlers.keySet());
    }

    public ImportBatchSummary importFile(
            ImportSourceType sourceType, String originalFileName, byte[] content, String periodLabel, String actor) {
        ImportSourceHandler handler = handlers.get(sourceType);
        if (handler == null) {
            throw new DomainException(
                    "unsupported-source-type",
                    HttpStatus.BAD_REQUEST,
                    "No importer is available for " + sourceType + "; supported: " + supportedSourceTypes());
        }
        String fileName = safeFileName(originalFileName);
        UUID batchId = transactionTemplate.execute(
                status -> createBatch(sourceType, fileName, sha256(content), periodLabel, actor));

        TabularData data;
        try {
            data = TabularFileReader.read(fileName, content);
            validateHeaders(handler, data);
        } catch (ImportFormatException exception) {
            markFailed(batchId);
            throw exception;
        }

        try {
            ImportBatch batch = transactionTemplate.execute(status -> process(batchId, handler, data));
            eventPublisher.publishEvent(new ImportCompletedEvent(batchId, sourceType, batch.getImportedCount()));
            return ImportBatchSummary.from(batch);
        } catch (RuntimeException exception) {
            log.error("Import batch {} ({}) failed", batchId, sourceType, exception);
            markFailed(batchId);
            throw new DomainException(
                    "import-failed",
                    HttpStatus.UNPROCESSABLE_CONTENT,
                    "The import could not be completed; batch " + batchId + " was marked FAILED");
        }
    }

    private UUID createBatch(
            ImportSourceType sourceType, String fileName, String sha256, String periodLabel, String actor) {
        ImportBatch batch = new ImportBatch();
        batch.setSourceType(sourceType);
        batch.setFileName(fileName);
        batch.setContentSha256(sha256);
        batch.setPeriodLabel(periodLabel == null || periodLabel.isBlank() ? null : periodLabel.strip());
        batch.setStatus(ImportBatchStatus.PENDING);
        batch.setImportedBy(actor);
        batch.setStartedAt(Instant.now(clock));
        return batchRepository.save(batch).getId();
    }

    ImportBatch process(UUID batchId, ImportSourceHandler handler, TabularData data) {
        long started = System.nanoTime();
        ImportBatch batch = batchRepository
                .findById(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("Import batch", batchId));
        ImportContext context = new ImportContext(batch);
        for (SourceRecord record : data.records()) {
            RowOutcome outcome;
            try {
                outcome = handler.importRow(record, context);
            } catch (InvalidRowException exception) {
                outcome = RowOutcome.rejected(exception.getCode(), exception.getMessage());
            }
            context.record(record.rowNumber(), outcome);
        }
        handler.complete(context);

        Map<Integer, SourceRecord> recordsByRow = new java.util.HashMap<>();
        data.records().forEach(record -> recordsByRow.put(record.rowNumber(), record));
        List<ImportRow> rows = new ArrayList<>(data.records().size());
        int imported = 0;
        int diagnostics = 0;
        for (Map.Entry<Integer, RowOutcome> entry : context.outcomes().entrySet()) {
            RowOutcome outcome = entry.getValue();
            ImportRow row = new ImportRow();
            row.setBatch(batch);
            row.setSourceRowNumber(entry.getKey());
            row.setRawPayload(objectMapper.writeValueAsString(
                    recordsByRow.get(entry.getKey()).values()));
            row.setDisposition(outcome.disposition());
            row.setDiagnosticCode(outcome.code() == null ? null : outcome.code().name());
            row.setDiagnosticMessage(truncate(outcome.message(), 4000));
            row.setLearningActivity(outcome.activity());
            rows.add(row);
            if (outcome.disposition() == ImportDisposition.IMPORTED) {
                imported++;
            }
            if (outcome.code() != null && outcome.code().severity() != DiagnosticSeverity.INFO) {
                diagnostics++;
            }
        }
        rowRepository.saveAll(rows);

        batch.setRowCount(rows.size());
        batch.setImportedCount(imported);
        batch.setDiagnosticCount(diagnostics);
        batch.setStatus(diagnostics == 0 ? ImportBatchStatus.COMPLETED : ImportBatchStatus.COMPLETED_WITH_DIAGNOSTICS);
        batch.setFinishedAt(Instant.now(clock));
        log.info(
                "Import batch {} ({}) finished: {} rows, {} imported, {} diagnostics in {} ms",
                batchId,
                batch.getSourceType(),
                rows.size(),
                imported,
                diagnostics,
                (System.nanoTime() - started) / 1_000_000);
        return batchRepository.save(batch);
    }

    private void markFailed(UUID batchId) {
        transactionTemplate.executeWithoutResult(
                status -> batchRepository.findById(batchId).ifPresent(batch -> {
                    batch.setStatus(ImportBatchStatus.FAILED);
                    batch.setFinishedAt(Instant.now(clock));
                    batchRepository.save(batch);
                }));
    }

    static void validateHeaders(ImportSourceHandler handler, TabularData data) {
        List<String> missing = handler.requiredHeaders().stream()
                .filter(header -> !data.headers().contains(header))
                .sorted()
                .toList();
        if (!missing.isEmpty()) {
            throw new ImportFormatException(
                    "The file does not match " + handler.sourceType() + "; missing columns: " + missing);
        }
    }

    static String safeFileName(String originalFileName) {
        if (originalFileName == null || originalFileName.isBlank()) {
            return "upload";
        }
        String name = Path.of(originalFileName.replace('\\', '/')).getFileName().toString();
        return truncate(name, 512);
    }

    static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
