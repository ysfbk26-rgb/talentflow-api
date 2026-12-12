package com.talentflow_api.imports.handler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.catalogue.domain.LearningProvider;
import com.talentflow_api.catalogue.domain.ProviderCode;
import com.talentflow_api.catalogue.repository.CourseRepository;
import com.talentflow_api.catalogue.repository.LearningProviderRepository;
import com.talentflow_api.imports.domain.ImportBatch;
import com.talentflow_api.imports.domain.ImportDisposition;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.repository.PlatformAccessRepository;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.RowOutcome;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.service.EmployeeIdentityIndex;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PlatformAccessImportHandlerTest {

    private final PlatformAccessRepository accessRepository = mock(PlatformAccessRepository.class);
    private final LearningProviderRepository providers = mock(LearningProviderRepository.class);
    private final CourseRepository courses = mock(CourseRepository.class);
    private final EmployeeIdentityResolver resolver = mock(EmployeeIdentityResolver.class);
    private final PlatformAccessImportHandler handler =
            new PlatformAccessImportHandler(accessRepository, new ReferenceLookups(providers, courses, resolver));

    private ImportContext context;
    private Employee employee;
    private LearningProvider provider;

    @BeforeEach
    void importRun() {
        ImportBatch batch = new ImportBatch();
        batch.setFileName("access.csv");
        context = new ImportContext(batch);
        employee = new Employee();
        employee.setId(UUID.randomUUID());
        employee.setEmailKlx("ada@example.invalid");
        EmployeeIdentityIndex index = new EmployeeIdentityIndex();
        index.track(employee);
        when(resolver.loadIndex()).thenReturn(index);
        provider = new LearningProvider();
        provider.setId(UUID.randomUUID());
        provider.setCode(ProviderCode.LINKEDIN);
        when(providers.findByCode(ProviderCode.LINKEDIN)).thenReturn(Optional.of(provider));
        when(accessRepository.findByEmployeeIdAndProviderId(any(), any())).thenReturn(Optional.empty());
        when(accessRepository.findByAccessCode(any())).thenReturn(Optional.empty());
        when(accessRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void exposesPlatformAccessMetadata() {
        assertThat(handler.sourceType()).isEqualTo(ImportSourceType.PLATFORM_ACCESS);
        assertThat(handler.requiredHeaders()).contains("AccessID", "EmployeeEmail", "Provider");
    }

    @Test
    void duplicateAccessIdIsSkipped() {
        RowOutcome first = handler.importRow(new SourceRecord(2, accessRow()), context);
        RowOutcome second = handler.importRow(new SourceRecord(3, accessRow()), context);

        assertThat(first.disposition()).isEqualTo(ImportDisposition.IMPORTED);
        assertThat(second.disposition()).isEqualTo(ImportDisposition.DUPLICATE);
        assertThat(second.code()).isEqualTo(ImportDiagnosticCode.DUPLICATE_IN_FILE);
    }

    @Test
    void unmatchedEmployeeEmailIsRejected() {
        Map<String, String> values = accessRow();
        values.put("EmployeeEmail", "missing@example.invalid");

        assertThatThrownBy(() -> handler.importRow(new SourceRecord(2, values), context))
                .isInstanceOf(InvalidRowException.class)
                .hasFieldOrPropertyWithValue("code", ImportDiagnosticCode.UNMATCHED_EMAIL);
    }

    @Test
    void importsAccessForKnownEmployee() {
        RowOutcome outcome = handler.importRow(new SourceRecord(2, accessRow()), context);

        assertThat(outcome.disposition()).isEqualTo(ImportDisposition.IMPORTED);
        verify(accessRepository).save(any());
    }

    @Test
    void stateParserMapsKnownLabels() {
        assertThat(PlatformAccessImportHandler.state("Active"))
                .isEqualTo(com.talentflow_api.imports.domain.PlatformAccessState.ACTIVE);
        assertThat(PlatformAccessImportHandler.state(null))
                .isEqualTo(com.talentflow_api.imports.domain.PlatformAccessState.UNKNOWN);
    }

    private static Map<String, String> accessRow() {
        Map<String, String> values = new HashMap<>();
        values.put("AccessID", "ACC-1");
        values.put("EmployeeEmail", "ada@example.invalid");
        values.put("Provider", "LinkedIn");
        values.put("State", "Active");
        values.put("RenewalDate", "2026-12-31");
        return values;
    }
}
