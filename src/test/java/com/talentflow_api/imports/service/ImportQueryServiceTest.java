package com.talentflow_api.imports.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.imports.domain.ImportBatch;
import com.talentflow_api.imports.domain.ImportBatchStatus;
import com.talentflow_api.imports.domain.ImportDisposition;
import com.talentflow_api.imports.domain.ImportRow;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.repository.ImportBatchRepository;
import com.talentflow_api.imports.repository.ImportRowRepository;
import com.talentflow_api.imports.repository.ImportRowRepository.CodeCount;
import com.talentflow_api.imports.repository.ImportRowRepository.DispositionCount;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

class ImportQueryServiceTest {

    private final ImportBatchRepository batchRepository = mock(ImportBatchRepository.class);
    private final ImportRowRepository rowRepository = mock(ImportRowRepository.class);
    private final ImportQueryService service = new ImportQueryService(batchRepository, rowRepository);

    private final UUID batchId = UUID.randomUUID();

    @Test
    void batchesFiltersBySourceType() {
        ImportBatch batch = batch();
        when(batchRepository.findAll(any(Specification.class), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(batch)));

        var page = service.batches(ImportSourceType.HR_REGISTER, PageRequest.of(0, 5));

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().getFirst().fileName()).isEqualTo("hr.csv");
    }

    @Test
    void batchBuildsDispositionAndDuplicateSummaries() {
        ImportBatch batch = batch();
        when(batchRepository.findById(batchId)).thenReturn(Optional.of(batch));
        DispositionCount dispositionCount = mock(DispositionCount.class);
        when(dispositionCount.getDisposition()).thenReturn(ImportDisposition.IMPORTED);
        when(dispositionCount.getTotal()).thenReturn(3L);
        when(rowRepository.countByDisposition(batchId)).thenReturn(List.of(dispositionCount));
        CodeCount codeCount = mock(CodeCount.class);
        when(codeCount.getCode()).thenReturn("INVALID_ROW");
        when(codeCount.getTotal()).thenReturn(1L);
        when(rowRepository.countByDiagnosticCode(batchId)).thenReturn(List.of(codeCount));
        ImportBatch sibling = batch();
        sibling.setId(UUID.randomUUID());
        when(batchRepository.findBySourceTypeAndContentSha256(batch.getSourceType(), batch.getContentSha256()))
                .thenReturn(List.of(batch, sibling));

        ImportQueryService.ImportBatchDetail detail = service.batch(batchId);

        assertThat(detail.dispositionCounts().get(ImportDisposition.IMPORTED)).isEqualTo(3);
        assertThat(detail.diagnosticCodeCounts()).containsEntry("INVALID_ROW", 1L);
        assertThat(detail.otherBatchesWithSameContent()).hasSize(1);

        when(batchRepository.findById(batchId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.batch(batchId)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void diagnosticsRequiresExistingBatch() {
        when(batchRepository.existsById(batchId)).thenReturn(false);
        assertThatThrownBy(() -> service.diagnostics(batchId, null, null, null, PageRequest.of(0, 10)))
                .isInstanceOf(ResourceNotFoundException.class);

        when(batchRepository.existsById(batchId)).thenReturn(true);
        ImportRow row = new ImportRow();
        row.setId(UUID.randomUUID());
        row.setSourceRowNumber(4);
        row.setDisposition(ImportDisposition.REJECTED);
        row.setDiagnosticCode(ImportDiagnosticCode.INVALID_ROW.name());
        row.setDiagnosticMessage("bad");
        row.setRawPayload("{}");
        row.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        when(rowRepository.findAll(any(Specification.class), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(row)));

        var page = service.diagnostics(
                batchId,
                DiagnosticSeverity.ERROR,
                ImportDisposition.REJECTED,
                ImportDiagnosticCode.INVALID_ROW,
                PageRequest.of(0, 5));
        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().getFirst().severity()).isEqualTo(DiagnosticSeverity.ERROR);
    }

    private ImportBatch batch() {
        ImportBatch batch = new ImportBatch();
        batch.setId(batchId);
        batch.setSourceType(ImportSourceType.HR_REGISTER);
        batch.setFileName("hr.csv");
        batch.setContentSha256("abc");
        batch.setStatus(ImportBatchStatus.COMPLETED);
        batch.setRowCount(10);
        batch.setImportedCount(8);
        batch.setDiagnosticCount(2);
        batch.setStartedAt(Instant.parse("2026-01-01T00:00:00Z"));
        batch.setFinishedAt(Instant.parse("2026-01-01T01:00:00Z"));
        return batch;
    }
}
