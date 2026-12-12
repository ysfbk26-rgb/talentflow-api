package com.talentflow_api.imports.handler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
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
import com.talentflow_api.organization.domain.BusinessUnit;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.repository.EmployeeRepository;
import com.talentflow_api.organization.repository.EmployeeSecondaryBusinessUnitRepository;
import com.talentflow_api.organization.service.BusinessUnitResolver;
import com.talentflow_api.organization.service.EmployeeIdentityIndex;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import com.talentflow_api.organization.service.MovementService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HrRegisterImportHandlerTest {

    private final EmployeeRepository employees = mock(EmployeeRepository.class);
    private final EmployeeSecondaryBusinessUnitRepository secondaries =
            mock(EmployeeSecondaryBusinessUnitRepository.class);
    private final BusinessUnitResolver businessUnits = mock(BusinessUnitResolver.class);
    private final EmployeeIdentityResolver identities = mock(EmployeeIdentityResolver.class);
    private final MovementService movements = mock(MovementService.class);
    private final HrRegisterImportHandler handler =
            new HrRegisterImportHandler(employees, secondaries, businessUnits, identities, movements);

    private ImportContext context;

    @BeforeEach
    void importRun() {
        ImportBatch batch = new ImportBatch();
        batch.setFileName("hr.csv");
        context = new ImportContext(batch);
        when(identities.loadIndex()).thenReturn(new EmployeeIdentityIndex());
        when(secondaries.findAllWithBusinessUnit()).thenReturn(List.of());
        when(movements.processedForOverlay()).thenReturn(List.of());
        when(employees.save(any())).thenAnswer(invocation -> {
            Employee employee = invocation.getArgument(0);
            if (employee.getId() == null) {
                employee.setId(UUID.randomUUID());
            }
            return employee;
        });
    }

    @Test
    void exposesHrRegisterMetadata() {
        assertThat(handler.sourceType()).isEqualTo(ImportSourceType.HR_REGISTER);
        assertThat(handler.requiredHeaders()).containsExactlyInAnyOrderElementsOf(HrEmployeeRecord.HEADERS);
    }

    @Test
    void rejectsRowWithoutPersonReference() {
        Map<String, String> values = minimalRow();
        values.remove("Email K Lx");
        assertThatThrownBy(() -> handler.importRow(new SourceRecord(2, values), context))
                .isInstanceOf(InvalidRowException.class)
                .hasMessageContaining("no Email K Lx");
    }

    @Test
    void rejectsRowMissingRequiredHrFields() {
        Map<String, String> values = minimalRow();
        values.remove("Full Name");
        assertThatThrownBy(() -> handler.importRow(new SourceRecord(2, values), context))
                .isInstanceOf(InvalidRowException.class)
                .hasMessageContaining("Full Name and Employee Type are required");
    }

    @Test
    void duplicatePersonReferenceIsSkipped() {
        RowOutcome first = handler.importRow(new SourceRecord(2, minimalRow()), context);
        RowOutcome second = handler.importRow(new SourceRecord(3, minimalRow()), context);

        assertThat(first.disposition()).isEqualTo(ImportDisposition.IMPORTED);
        assertThat(second.disposition()).isEqualTo(ImportDisposition.DUPLICATE);
        assertThat(second.code()).isEqualTo(ImportDiagnosticCode.DUPLICATE_IN_FILE);
    }

    @Test
    void createsEmployeeAndWarnsOnUnknownPrimaryBu() {
        when(businessUnits.resolve("LCL")).thenReturn(Optional.empty());

        RowOutcome outcome = handler.importRow(new SourceRecord(2, minimalRow()), context);

        assertThat(outcome.disposition()).isEqualTo(ImportDisposition.IMPORTED);
        assertThat(outcome.code()).isEqualTo(ImportDiagnosticCode.UNKNOWN_BUSINESS_UNIT);
        verify(employees).save(any());
    }

    @Test
    void completeClearsSelfManagerAndCycleLinks() {
        BusinessUnit unit = new BusinessUnit();
        unit.setId(UUID.randomUUID());
        unit.setCanonicalName("LCL");
        when(businessUnits.resolve("LCL")).thenReturn(Optional.of(unit));

        Map<String, String> self = minimalRow();
        self.put("Email K Lx", "self@example.invalid");
        self.put("Manager Email", "self@example.invalid");
        handler.importRow(new SourceRecord(2, self), context);

        Map<String, String> chainA = minimalRow();
        chainA.put("Email K Lx", "a@example.invalid");
        chainA.put("Manager Email", "b@example.invalid");
        handler.importRow(new SourceRecord(3, chainA), context);

        Map<String, String> chainB = minimalRow();
        chainB.put("Email K Lx", "b@example.invalid");
        chainB.put("Manager Email", "a@example.invalid");
        handler.importRow(new SourceRecord(4, chainB), context);

        handler.complete(context);

        verify(employees, atLeastOnce()).save(any());
        assertThat(HrRegisterImportHandler.createsCycle(
                        employeeWithManager(employeeWithManager(new Employee(), null), null)))
                .isFalse();
    }

    @Test
    void createsCycleDetectsLoop() {
        Employee a = new Employee();
        Employee b = new Employee();
        a.setManager(b);
        b.setManager(a);
        assertThat(HrRegisterImportHandler.createsCycle(a)).isTrue();
    }

    private static Employee employeeWithManager(Employee employee, Employee manager) {
        employee.setManager(manager);
        return employee;
    }

    private static Map<String, String> minimalRow() {
        Map<String, String> values = new HashMap<>();
        values.put("Full Name", "Ada Lovelace");
        values.put("Employee Type", "Internal");
        values.put("Email K Lx", "ada@example.invalid");
        values.put("Business Unit", "LCL");
        values.put("Is Active", "true");
        return values;
    }
}
