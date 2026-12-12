package com.talentflow_api.imports.service;

import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.imports.domain.ImportBatch;
import com.talentflow_api.imports.domain.ImportDisposition;
import com.talentflow_api.imports.domain.ImportRow;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.repository.ImportBatchRepository;
import com.talentflow_api.imports.repository.ImportRowRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side for import batches and their row diagnostics. */
@Service
@Transactional(readOnly = true)
public class ImportQueryService {

    private final ImportBatchRepository batchRepository;
    private final ImportRowRepository rowRepository;

    public ImportQueryService(ImportBatchRepository batchRepository, ImportRowRepository rowRepository) {
        this.batchRepository = batchRepository;
        this.rowRepository = rowRepository;
    }

    public Page<ImportBatchSummary> batches(ImportSourceType sourceType, Pageable pageable) {
        Specification<ImportBatch> spec = (root, query, cb) ->
                sourceType == null ? cb.conjunction() : cb.equal(root.get("sourceType"), sourceType);
        return batchRepository.findAll(spec, pageable).map(ImportBatchSummary::from);
    }

    public ImportBatchDetail batch(UUID batchId) {
        ImportBatch batch = batchRepository
                .findById(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("Import batch", batchId));
        Map<ImportDisposition, Long> dispositions = new EnumMap<>(ImportDisposition.class);
        Arrays.stream(ImportDisposition.values()).forEach(value -> dispositions.put(value, 0L));
        rowRepository
                .countByDisposition(batchId)
                .forEach(row -> dispositions.put(row.getDisposition(), row.getTotal()));
        Map<String, Long> codes = new TreeMap<>();
        rowRepository.countByDiagnosticCode(batchId).forEach(row -> codes.put(row.getCode(), row.getTotal()));
        List<ImportBatchSummary> sameContent =
                batchRepository
                        .findBySourceTypeAndContentSha256(batch.getSourceType(), batch.getContentSha256())
                        .stream()
                        .filter(other -> !other.getId().equals(batchId))
                        .map(ImportBatchSummary::from)
                        .toList();
        return new ImportBatchDetail(ImportBatchSummary.from(batch), dispositions, codes, sameContent);
    }

    /**
     * Rows carrying a diagnostic code, optionally narrowed by severity, disposition or code. Successful rows without
     * a diagnostic are not diagnostics and are never returned.
     */
    public Page<ImportDiagnostic> diagnostics(
            UUID batchId,
            DiagnosticSeverity severity,
            ImportDisposition disposition,
            ImportDiagnosticCode code,
            Pageable pageable) {
        if (!batchRepository.existsById(batchId)) {
            throw new ResourceNotFoundException("Import batch", batchId);
        }
        Specification<ImportRow> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("batch").get("id"), batchId));
            predicates.add(cb.isNotNull(root.get("diagnosticCode")));
            if (severity != null) {
                List<String> codes = Arrays.stream(ImportDiagnosticCode.values())
                        .filter(value -> value.severity() == severity)
                        .map(Enum::name)
                        .toList();
                predicates.add(root.get("diagnosticCode").in(codes));
            }
            if (disposition != null) {
                predicates.add(cb.equal(root.get("disposition"), disposition));
            }
            if (code != null) {
                predicates.add(cb.equal(root.get("diagnosticCode"), code.name()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        return rowRepository.findAll(spec, pageable).map(ImportDiagnostic::from);
    }

    public record ImportBatchDetail(
            ImportBatchSummary batch,
            Map<ImportDisposition, Long> dispositionCounts,
            Map<String, Long> diagnosticCodeCounts,
            List<ImportBatchSummary> otherBatchesWithSameContent) {}

    public record ImportDiagnostic(
            UUID id,
            int sourceRowNumber,
            ImportDisposition disposition,
            String code,
            DiagnosticSeverity severity,
            String message,
            String rawPayload,
            UUID learningActivityId,
            Instant createdAt) {

        static ImportDiagnostic from(ImportRow row) {
            return new ImportDiagnostic(
                    row.getId(),
                    row.getSourceRowNumber(),
                    row.getDisposition(),
                    row.getDiagnosticCode(),
                    ImportDiagnosticCode.severityOf(row.getDiagnosticCode()),
                    row.getDiagnosticMessage(),
                    row.getRawPayload(),
                    row.getLearningActivity() == null
                            ? null
                            : row.getLearningActivity().getId(),
                    row.getCreatedAt());
        }
    }
}
