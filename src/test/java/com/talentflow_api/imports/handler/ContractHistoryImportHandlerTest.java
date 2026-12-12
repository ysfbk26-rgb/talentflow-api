package com.talentflow_api.imports.handler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.imports.domain.ImportBatch;
import com.talentflow_api.imports.domain.ImportDisposition;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.RowOutcome;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.repository.EmployeeContractHistoryRepository;
import com.talentflow_api.organization.repository.EmployeeEmailAliasRepository;
import com.talentflow_api.organization.service.EmployeeIdentityIndex;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ContractHistoryImportHandlerTest {

    private final EmployeeContractHistoryRepository histories = mock(EmployeeContractHistoryRepository.class);
    private final EmployeeEmailAliasRepository aliases = mock(EmployeeEmailAliasRepository.class);
    private final EmployeeIdentityResolver identities = mock(EmployeeIdentityResolver.class);
    private final ContractHistoryImportHandler handler =
            new ContractHistoryImportHandler(histories, aliases, identities);

    private EmployeeIdentityIndex index;
    private ImportContext context;

    @BeforeEach
    void importRun() {
        index = new EmployeeIdentityIndex();
        when(identities.loadIndex()).thenReturn(index);
        when(histories.findAllWithEmployee()).thenReturn(List.of());
        ImportBatch batch = new ImportBatch();
        batch.setFileName("history.csv");
        context = new ImportContext(batch);
    }

    @Test
    void exposesContractHistoryMetadata() {
        assertThat(handler.sourceType()).isEqualTo(ImportSourceType.CONTRACT_HISTORY);
        assertThat(handler.requiredHeaders()).contains("PersonReference", "SourceRow");
    }

    @Test
    void requiresSourceRow() {
        Map<String, String> values = historyRow();
        values.remove("SourceRow");
        assertThatThrownBy(() -> handler.importRow(new SourceRecord(2, values), context))
                .isInstanceOf(InvalidRowException.class)
                .hasMessageContaining("SourceRow");
    }

    @Test
    void duplicatePersonReferenceAndSourceRowIsSkipped() {
        RowOutcome first = handler.importRow(new SourceRecord(2, historyRow()), context);
        RowOutcome second = handler.importRow(new SourceRecord(3, historyRow()), context);

        assertThat(first.disposition()).isEqualTo(ImportDisposition.UNMATCHED);
        assertThat(second.disposition()).isEqualTo(ImportDisposition.DUPLICATE);
        assertThat(second.code()).isEqualTo(ImportDiagnosticCode.DUPLICATE_IN_FILE);
    }

    @Test
    void unmatchedPersonKeepsHistoryUnlinked() {
        RowOutcome outcome = handler.importRow(new SourceRecord(2, historyRow()), context);

        assertThat(outcome.disposition()).isEqualTo(ImportDisposition.UNMATCHED);
        assertThat(outcome.message()).contains("does not identify a current employee");
        verify(histories).save(any());
    }

    @Test
    void linkedEmployeeImportsHistoryAndRegistersAlias() {
        Employee employee = new Employee();
        employee.setId(UUID.randomUUID());
        employee.setPersonReference("ada@example.invalid");
        employee.setEmailKlx("ada@example.invalid");
        index.track(employee);

        RowOutcome outcome = handler.importRow(new SourceRecord(2, historyRow()), context);

        assertThat(outcome.disposition()).isEqualTo(ImportDisposition.IMPORTED);
        verify(histories).save(any());
        verify(aliases).save(any());
    }

    private static Map<String, String> historyRow() {
        Map<String, String> values = new HashMap<>();
        values.put("PersonReference", "ada@example.invalid");
        values.put("SourceRow", "10");
        values.put("Full Name", "Ada Lovelace");
        values.put("Employee Type", "Internal");
        values.put("Email K Lx", "old@example.invalid");
        values.put("Is Active", "false");
        return values;
    }
}
