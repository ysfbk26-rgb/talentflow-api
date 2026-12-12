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
import com.talentflow_api.organization.repository.EmployeeMovementRepository;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class MovementImportHandlerTest {

    private final EmployeeMovementRepository movements = mock(EmployeeMovementRepository.class);
    private final EmployeeIdentityResolver identities = mock(EmployeeIdentityResolver.class);
    private final MovementImportHandler handler = new MovementImportHandler(
            movements, identities, JsonMapper.builder().build());

    private ImportContext context;

    @BeforeEach
    void importRun() {
        ImportBatch batch = new ImportBatch();
        batch.setFileName("movements.csv");
        context = new ImportContext(batch);
        when(movements.findByMovementCode(any())).thenReturn(Optional.empty());
        when(identities.findUnique(any())).thenReturn(Optional.empty());
    }

    @Test
    void exposesMovementsMetadata() {
        assertThat(handler.sourceType()).isEqualTo(ImportSourceType.MOVEMENTS);
        assertThat(handler.requiredHeaders()).contains("MovementID", "Scenario", "EffectiveDate");
    }

    @Test
    void rejectsUnsupportedScenario() {
        Map<String, String> values = movementRow();
        values.put("Scenario", "Retired");
        assertThatThrownBy(() -> handler.importRow(new SourceRecord(2, values), context))
                .isInstanceOf(InvalidRowException.class)
                .hasMessageContaining("not a supported movement scenario");
    }

    @Test
    void rejectsMissingEffectiveDate() {
        Map<String, String> values = movementRow();
        values.remove("EffectiveDate");
        assertThatThrownBy(() -> handler.importRow(new SourceRecord(2, values), context))
                .isInstanceOf(InvalidRowException.class)
                .hasMessageContaining("EffectiveDate is required");
    }

    @Test
    void duplicateMovementIdInFileIsSkipped() {
        RowOutcome first = handler.importRow(new SourceRecord(2, movementRow()), context);
        RowOutcome second = handler.importRow(new SourceRecord(3, movementRow()), context);

        assertThat(first.disposition()).isEqualTo(ImportDisposition.IMPORTED);
        assertThat(second.disposition()).isEqualTo(ImportDisposition.DUPLICATE);
        assertThat(second.code()).isEqualTo(ImportDiagnosticCode.DUPLICATE_IN_FILE);
    }

    @Test
    void createsMovementDefinition() {
        RowOutcome outcome = handler.importRow(new SourceRecord(2, movementRow()), context);

        assertThat(outcome.disposition()).isEqualTo(ImportDisposition.IMPORTED);
        assertThat(outcome.message()).contains("MOV-1");
        verify(movements).save(any());
    }

    @Test
    void scenarioParserNormalizesLabels() {
        assertThat(MovementImportHandler.scenario("Internal Mobility"))
                .isEqualTo(com.talentflow_api.organization.domain.MovementScenario.INTERNAL_MOBILITY);
    }

    private static Map<String, String> movementRow() {
        Map<String, String> values = new HashMap<>();
        values.put("MovementID", "MOV-1");
        values.put("Scenario", "Internal Mobility");
        values.put("EffectiveDate", "2026-03-01");
        values.put("BeforeJSON", "{\"team\":\"A\"}");
        values.put("AfterJSON", "{\"team\":\"B\"}");
        return values;
    }
}
