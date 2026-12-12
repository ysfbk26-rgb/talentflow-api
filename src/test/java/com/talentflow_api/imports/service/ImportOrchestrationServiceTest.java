package com.talentflow_api.imports.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.imports.domain.ImportBatch;
import com.talentflow_api.imports.domain.ImportBatchStatus;
import com.talentflow_api.imports.domain.ImportDisposition;
import com.talentflow_api.imports.domain.ImportRow;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.parsing.ImportFormatException;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.repository.ImportBatchRepository;
import com.talentflow_api.imports.repository.ImportRowRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

class ImportOrchestrationServiceTest {

    private final ImportBatchRepository batches = mock(ImportBatchRepository.class);
    private final ImportRowRepository rows = mock(ImportRowRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final AtomicReference<ImportBatch> saved = new AtomicReference<>();
    private ImportOrchestrationService service;

    /** Matches by email column only: known@ → imported, dup@ → duplicate, other emails → unmatched. */
    static final class FakeHandler implements ImportSourceHandler {
        @Override
        public ImportSourceType sourceType() {
            return ImportSourceType.PLATFORM_ACCESS;
        }

        @Override
        public Set<String> requiredHeaders() {
            return Set.of("AccessID", "EmployeeEmail");
        }

        @Override
        public RowOutcome importRow(SourceRecord record, ImportContext context) {
            String email = record.require("EmployeeEmail");
            return switch (email) {
                case "known@example.invalid" -> RowOutcome.imported("created");
                case "dup@example.invalid" -> RowOutcome.unchanged("Access");
                case "bad" -> throw new InvalidRowException("bad row");
                default -> RowOutcome.unmatched("no employee for " + email, null);
            };
        }
    }

    @BeforeEach
    void setUp() {
        when(batches.save(any())).thenAnswer(invocation -> {
            ImportBatch batch = invocation.getArgument(0);
            if (batch.getId() == null) {
                batch.setId(UUID.randomUUID());
            }
            saved.set(batch);
            return batch;
        });
        when(batches.findById(any())).thenAnswer(invocation -> Optional.ofNullable(saved.get()));
        service = new ImportOrchestrationService(
                List.of(new FakeHandler()),
                batches,
                rows,
                new TransactionTemplate(mock(PlatformTransactionManager.class)),
                events,
                JsonMapper.builder().build(),
                Clock.systemUTC());
    }

    @Test
    @SuppressWarnings("unchecked")
    void recordsEveryRowWithItsDiagnosticAndCounts() {
        String csv =
                "AccessID,EmployeeEmail\nACC1,known@example.invalid\nACC2,orphan@example.invalid\nACC3,dup@example.invalid\nACC4,bad\n";

        ImportBatchSummary summary = service.importFile(
                ImportSourceType.PLATFORM_ACCESS,
                "C:\\data\\Platform_Access.csv",
                csv.getBytes(StandardCharsets.UTF_8),
                null,
                "training@example.invalid");

        assertThat(summary.fileName()).isEqualTo("Platform_Access.csv");
        assertThat(summary.rowCount()).isEqualTo(4);
        assertThat(summary.importedCount()).isEqualTo(1);
        assertThat(summary.diagnosticCount()).as("duplicate is informational").isEqualTo(2);
        assertThat(summary.status()).isEqualTo(ImportBatchStatus.COMPLETED_WITH_DIAGNOSTICS);
        assertThat(summary.contentSha256()).hasSize(64);

        ArgumentCaptor<List<ImportRow>> captor = ArgumentCaptor.forClass(List.class);
        verify(rows).saveAll(captor.capture());
        List<ImportRow> recorded = captor.getValue();
        assertThat(recorded).extracting(ImportRow::getSourceRowNumber).containsExactly(2, 3, 4, 5);
        assertThat(recorded.get(1).getDisposition()).isEqualTo(ImportDisposition.UNMATCHED);
        assertThat(recorded.get(1).getDiagnosticCode()).isEqualTo("UNMATCHED_EMAIL");
        assertThat(recorded.get(1).getRawPayload()).contains("orphan@example.invalid");
        assertThat(recorded.get(2).getDiagnosticCode()).isEqualTo("DUPLICATE_SKIPPED");
        assertThat(recorded.get(3).getDisposition()).isEqualTo(ImportDisposition.REJECTED);
        assertThat(recorded.get(3).getDiagnosticCode()).isEqualTo("INVALID_ROW");
        verify(events).publishEvent(any(ImportCompletedEvent.class));
    }

    @Test
    void missingHeadersFailTheBatchBeforeAnyRow() {
        byte[] csv = "Wrong,Headers\n1,2\n".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> service.importFile(ImportSourceType.PLATFORM_ACCESS, "x.csv", csv, null, "t"))
                .isInstanceOf(ImportFormatException.class)
                .hasMessageContaining("AccessID");
        assertThat(saved.get().getStatus()).isEqualTo(ImportBatchStatus.FAILED);
    }

    @Test
    void unsupportedSourceTypeIsRefused() {
        assertThatThrownBy(() -> service.importFile(ImportSourceType.MOVEMENTS, "m.csv", new byte[] {1}, null, "t"))
                .hasMessageContaining("No importer");
    }
}
