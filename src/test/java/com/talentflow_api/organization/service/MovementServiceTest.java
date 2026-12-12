package com.talentflow_api.organization.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.compliance.service.ComplianceEngineService;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.organization.domain.BusinessUnit;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.domain.EmployeeMovement;
import com.talentflow_api.organization.domain.EmployeeType;
import com.talentflow_api.organization.domain.Gender;
import com.talentflow_api.organization.domain.MovementScenario;
import com.talentflow_api.organization.repository.EmployeeMovementRepository;
import com.talentflow_api.organization.repository.EmployeeRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

class MovementServiceTest {

    private final EmployeeMovementRepository movements = mock(EmployeeMovementRepository.class);
    private final EmployeeRepository employees = mock(EmployeeRepository.class);
    private final BusinessUnitResolver businessUnits = mock(BusinessUnitResolver.class);
    private final EmployeeIdentityResolver identities = mock(EmployeeIdentityResolver.class);
    private final BusinessParameterService parameters = mock(BusinessParameterService.class);
    private final AuditTrail auditTrail = mock(AuditTrail.class);
    private final ComplianceEngineService engine = mock(ComplianceEngineService.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);

    private final MovementService service = new MovementService(
            movements, employees, businessUnits, identities, parameters, auditTrail, engine, new ObjectMapper(), jdbc);

    private final LocalDate ref = LocalDate.of(2026, 6, 1);

    @BeforeEach
    void referenceDateAndLock() {
        when(parameters.referenceDate()).thenReturn(ref);
        when(jdbc.queryForList(contains("pg_advisory_xact_lock"), eq(3_000_003L)))
                .thenReturn(List.of());
    }

    @Test
    void listSortsAndMapsStatus() {
        EmployeeMovement due = movement("M001", MovementScenario.EMPLOYEE_DATA_CHANGE, ref.minusDays(1));
        EmployeeMovement future = movement("M002", MovementScenario.EMPLOYEE_DATA_CHANGE, ref.plusDays(1));
        future.setProcessedAt(Instant.now());
        when(movements.findAll()).thenReturn(List.of(future, due));

        var dtos = service.list();

        assertThat(dtos).hasSize(2);
        assertThat(dtos.get(0).movementId()).isEqualTo("M001");
        assertThat(dtos.get(0).due()).isTrue();
        assertThat(dtos.get(1).status()).isEqualTo("APPLIED");
        assertThat(dtos.get(1).due()).isFalse();
    }

    @Test
    void applyDueSkipsCountsAndRecalculatesWhenApplied() {
        EmployeeMovement applied = movement("M010", MovementScenario.EMPLOYEE_DATA_CHANGE, ref);
        applied.setProcessedAt(Instant.now());
        EmployeeMovement later = movement("M011", MovementScenario.EMPLOYEE_DATA_CHANGE, ref.plusDays(5));
        EmployeeMovement fail = movement("M012", MovementScenario.EMPLOYEE_DATA_CHANGE, ref);
        fail.setEmployeeEmailBefore("missing@example.invalid");
        fail.setBeforeState("{}");
        fail.setAfterState("{\"Full Name\": \"Ghost\"}");
        Employee employee = EmployeeIdentityResolverTest.employee("Ada");
        employee.setEmailKlx("ada@example.invalid");
        EmployeeMovement ok = movement("M013", MovementScenario.EMPLOYEE_DATA_CHANGE, ref);
        ok.setEmployee(employee);
        ok.setBeforeState("{\"Full Name\": \"Ada\"}");
        ok.setAfterState("{\"Full Name\": \"Ada Lovelace\", \"Job Title\": \"Dev\"}");
        when(movements.findAll()).thenReturn(List.of(applied, later, fail, ok));
        when(identities.findUnique("missing@example.invalid")).thenReturn(Optional.empty());
        when(jdbc.queryForList(contains("ifcam_external_id"), eq(UUID.class), any()))
                .thenReturn(List.of());
        when(employees.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        var result = service.applyDue("TRAINING");

        assertThat(result.applied()).isEqualTo(1);
        assertThat(result.alreadyApplied()).isEqualTo(1);
        assertThat(result.notDue()).isEqualTo(1);
        assertThat(result.failed()).isEqualTo(1);
        assertThat(result.complianceRecalculated()).isTrue();
        verify(engine).recompute("TRAINING");
        verify(auditTrail).record(any());
    }

    @Test
    void applyDueAppliesNewJoinerDepartureAndInternalization() {
        EmployeeMovement joiner = movement("M020", MovementScenario.NEW_JOINER, ref);
        joiner.setBeforeState("{}");
        joiner.setAfterState("{\"Full Name\": \"New Hire\", \"Email K Lx\": \"new.hire@example.invalid\"}");
        joiner.setProvenance("import");
        when(employees.findByPersonReference("new.hire@example.invalid")).thenReturn(Optional.empty());
        when(employees.saveAndFlush(any())).thenAnswer(inv -> {
            Employee e = inv.getArgument(0);
            if (e.getId() == null) {
                e.setId(UUID.randomUUID());
            }
            return e;
        });

        Employee existing = EmployeeIdentityResolverTest.employee("Leaver");
        existing.setId(UUID.randomUUID());
        existing.setEmailKlx("leave@example.invalid");
        existing.setActive(true);
        EmployeeMovement departure = movement("M021", MovementScenario.DEPARTURE, ref);
        departure.setEmployee(existing);
        departure.setBeforeState("{\"Is Active\": true}");
        departure.setAfterState("{\"Is Active\": false}");

        Employee internal = EmployeeIdentityResolverTest.employee("Intern");
        internal.setId(UUID.randomUUID());
        internal.setEmployeeType(EmployeeType.EXTERNAL);
        EmployeeMovement internalization = movement("M022", MovementScenario.INTERNALIZATION, ref);
        internalization.setEmployee(internal);
        internalization.setBeforeState("{\"Employee Type\": \"External\"}");
        internalization.setAfterState("{\"Employee Type\": \"Internal\"}");

        when(movements.findAll()).thenReturn(List.of(joiner, departure, internalization));
        when(jdbc.queryForList(anyString(), eq(UUID.class), any())).thenReturn(List.of());

        var result = service.applyDue("MANAGER");

        assertThat(result.applied()).isEqualTo(3);
        assertThat(joiner.getProcessedAt()).isNotNull();
        assertThat(existing.isActive()).isFalse();
        assertThat(existing.getLeaveDate()).isEqualTo(ref);
        assertThat(internal.getEmployeeType()).isEqualTo(EmployeeType.INTERNAL);
        assertThat(internal.getInternalizationDate()).isEqualTo(ref);
    }

    @Test
    void applyRecordsNotesForUnsupportedBuManagerDriftAndExternalId() {
        Employee employee = EmployeeIdentityResolverTest.employee("Bob");
        UUID id = UUID.randomUUID();
        employee.setId(id);
        employee.setEmailKlx("bob@example.invalid");
        EmployeeMovement movement = movement("M030", MovementScenario.BU_CHANGE, ref);
        movement.setEmployee(employee);
        movement.setEmployeeExternalIdBefore("EXT-OLD");
        movement.setEmployeeEmailBefore("old@example.invalid");
        movement.setBeforeState("{\"Business Unit\": \"Alpha\", \"Full Name\": \"Bob\"}");
        movement.setAfterState(
                "{\"Business Unit\": \"Unknown\", \"Manager Email\": \"bob@example.invalid\", \"Full Name\": \"Bob Smith\"}");
        when(movements.findAll()).thenReturn(List.of(movement));
        when(businessUnits.resolve("Unknown")).thenReturn(Optional.empty());
        when(identities.findUnique("bob@example.invalid")).thenReturn(Optional.of(employee));
        when(jdbc.queryForObject(contains("ifcam_external_id"), eq(Long.class), eq("EXT-OLD"), eq(id)))
                .thenReturn(0L);
        when(employees.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        service.applyDue("TRAINING");

        assertThat(movement.getProcessMessage()).contains("Business Unit");
        assertThat(movement.getProcessMessage()).contains("manager");
        assertThat(employee.getIfcamExternalId()).isEqualTo("EXT-OLD");
        verify(jdbc).update(contains("employee_email_aliases"), any(Object[].class));
    }

    @Test
    void reassertProcessedUpdatesEmployeesAndAudits() {
        Employee employee = EmployeeIdentityResolverTest.employee("Carol");
        employee.setId(UUID.randomUUID());
        employee.setFullName("Carol");
        EmployeeMovement movement = movement("M040", MovementScenario.EMPLOYEE_DATA_CHANGE, ref);
        movement.setProcessedAt(Instant.now());
        movement.setEmployee(employee);
        movement.setAfterState("{\"Full Name\": \"Carol Updated\", \"Gender\": \"female\"}");
        when(movements.findAll()).thenReturn(List.of(movement));
        when(employees.save(any())).thenAnswer(inv -> inv.getArgument(0));

        int changed = service.reassertProcessed();

        assertThat(changed).isEqualTo(1);
        assertThat(employee.getFullName()).isEqualTo("Carol Updated");
        assertThat(employee.getGender()).isEqualTo(Gender.FEMALE);
        verify(auditTrail).record(any());
    }

    @Test
    void processedForOverlayAndOverlayProcessedApplyMovementAfterStates() {
        Employee employee = EmployeeIdentityResolverTest.employee("Dan");
        UUID empId = UUID.randomUUID();
        employee.setId(empId);
        employee.setActive(true);
        EmployeeMovement internal = movement("M050", MovementScenario.INTERNALIZATION, ref);
        internal.setProcessedAt(Instant.now());
        internal.setEmployee(employee);
        internal.setAfterState("{\"Employee Type\": \"Internal\"}");
        EmployeeMovement departure = movement("M051", MovementScenario.DEPARTURE, ref.plusDays(1));
        departure.setProcessedAt(Instant.now());
        departure.setEmployee(employee);
        departure.setAfterState("{\"Is Active\": false}");
        when(movements.findAll()).thenReturn(List.of(internal, departure));

        List<EmployeeMovement> overlayList = service.processedForOverlay();
        assertThat(overlayList).hasSize(2);

        Employee target = new Employee();
        target.setId(empId);
        service.overlayProcessed(target, overlayList);

        assertThat(target.getEmployeeType()).isEqualTo(EmployeeType.INTERNAL);
        assertThat(target.isActive()).isFalse();
        assertThat(target.getLeaveDate()).isEqualTo(ref.plusDays(1));

        Employee noId = new Employee();
        service.overlayProcessed(noId);
        assertThat(noId.getEmployeeType()).isNull();
    }

    @Test
    void fingerprintCapturesPrimaryBusinessUnitId() {
        Employee employee = EmployeeIdentityResolverTest.employee("Eve");
        employee.setEmployeeType(EmployeeType.INTERNAL);
        BusinessUnit bu = new BusinessUnit();
        UUID buId = UUID.randomUUID();
        bu.setId(buId);
        bu.setCanonicalName("Ops");
        employee.setPrimaryBusinessUnit(bu);

        String fp = MovementService.fingerprint(employee);

        assertThat(fp).contains("Eve");
        assertThat(fp).endsWith(buId.toString());
    }

    @Test
    void newJoinerWithoutEmailFailsApply() {
        EmployeeMovement movement = movement("M060", MovementScenario.NEW_JOINER, ref);
        movement.setBeforeState("{}");
        movement.setAfterState("{\"Full Name\": \"No Email\"}");
        when(movements.findAll()).thenReturn(List.of(movement));

        var result = service.applyDue("TRAINING");

        assertThat(result.failed()).isEqualTo(1);
        assertThat(movement.getProcessMessage()).startsWith("FAILED:");
        verify(employees, never()).saveAndFlush(any());
        verify(engine, never()).recompute(anyString());
    }

    private static EmployeeMovement movement(String code, MovementScenario scenario, LocalDate effective) {
        EmployeeMovement m = new EmployeeMovement();
        m.setId(UUID.randomUUID());
        m.setMovementCode(code);
        m.setScenario(scenario);
        m.setEffectiveDate(effective);
        m.setBeforeState("{}");
        m.setAfterState("{}");
        return m;
    }
}
