package com.talentflow_api.ifcam.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.compliance.service.PiforRuleMatcher;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.ifcam.service.IfcamDirectoryStore.StoredRow;
import com.talentflow_api.ifcam.service.IfcamDtos.SyncRunDto;
import com.talentflow_api.organization.service.MovementService;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;

class IfcamSyncServiceTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final BusinessParameterService parameters = mock(BusinessParameterService.class);
    private final AuditTrail auditTrail = mock(AuditTrail.class);
    private final MovementService movements = mock(MovementService.class);
    private final IfcamDirectoryStore store = mock(IfcamDirectoryStore.class);

    private final IfcamSyncService service = new IfcamSyncService(jdbc, parameters, auditTrail, movements, store);

    private final LocalDate ref = LocalDate.of(2026, 6, 1);
    private final UUID baselineId = UUID.randomUUID();
    private final UUID outputId = UUID.randomUUID();

    @BeforeEach
    void defaults() {
        when(parameters.referenceDate()).thenReturn(ref);
        when(jdbc.queryForList(contains("business_parameters"), eq(String.class), anyString()))
                .thenReturn(List.of());
        when(jdbc.query(contains("pifor_applicability_rules"), any(RowMapper.class)))
                .thenReturn(List.of());
        doAnswer(noOpCallback()).when(jdbc).query(contains("employee_email_aliases"), any(RowCallbackHandler.class));
        doAnswer(noOpCallback()).when(jdbc).query(contains("employee_movements"), any(RowCallbackHandler.class));
        when(jdbc.batchUpdate(anyString(), any(List.class))).thenReturn(new int[] {1});
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        stubEmployees();
    }

    @Test
    void reconcilePreservesAbsentHrRowsAndAddsActiveJoiners() {
        Map<String, String> orphan = baselineRow("GONE1", "gone@example.invalid");
        Map<String, String> prm = baselineRow(IfcamSyncService.PRM_EXTERNAL_ID, IfcamSyncService.PRM_EMAIL);
        UUID joinerId = UUID.randomUUID();
        UUID missingManager = UUID.randomUUID();
        stubEmployees(withManager(
                employeeRow(joinerId, "New Person", "INTERNAL", "NK1", null, "new@example.invalid", "STR1", true, null),
                missingManager));

        IfcamSyncService.Reconciliation rec = service.reconcile(List.of(stored(orphan), stored(prm)), ref);

        assertThat(rec.rows()).hasSize(3);
        assertThat(rec.issues())
                .extracting(IfcamSyncService.Issue::code)
                .contains("ABSENT_FROM_HR", "NO_PIFOR_RULE", "MANAGER_PRM_FALLBACK");
        assertThat(rec.assignedExternalIds()).containsKey(joinerId);
        assertThat(rec.changes()).isNotEmpty();
    }

    @Test
    void reconcileFlagsIdentityConflictAndUnknownBu() {
        Map<String, String> baseline = baselineRow("ROW1", "shared@example.invalid");
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        stubEmployees(
                employeeRow(first, "One", "INTERNAL", "A", null, "shared@example.invalid", null, true, "OTHER-ID"),
                employeeRow(second, "Two", "INTERNAL", "B", null, "other@example.invalid", "STR2", false, null));

        IfcamSyncService.Reconciliation rec = service.reconcile(List.of(stored(baseline)), ref);

        assertThat(rec.issues())
                .extracting(IfcamSyncService.Issue::code)
                .contains("IDENTITY_CONFLICT", "QUARANTINED_UNKNOWN_BU");
    }

    @Test
    void reconcileLinksMovementHistoryAndPrmRow() {
        Map<String, String> baseline = baselineRow("MOV1", "move@example.invalid");
        UUID employeeId = UUID.randomUUID();
        stubEmployees(
                employeeRow(employeeId, "Moved", "INTERNAL", "MV1", null, "move@example.invalid", "STR1", true, null));
        doAnswer(inv -> {
                    RowCallbackHandler h = inv.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.getString(1)).thenReturn("MOV1");
                    when(rs.getObject(2, UUID.class)).thenReturn(employeeId);
                    h.processRow(rs);
                    return null;
                })
                .when(jdbc)
                .query(contains("employee_movements"), any(RowCallbackHandler.class));
        Map<String, String> prm = baselineRow(IfcamSyncService.PRM_EXTERNAL_ID, IfcamSyncService.PRM_EMAIL);

        IfcamSyncService.Reconciliation rec = service.reconcile(List.of(stored(baseline), stored(prm)), ref);

        assertThat(rec.assignedExternalIds()).containsEntry(employeeId, "MOV1");
        assertThat(rec.rows()).anyMatch(r -> IfcamSyncService.PRM_EXTERNAL_ID.equals(r.get("ExternalId")));
    }

    @Test
    void reconcileClearsInvalidManagersAndBreaksCycles() {
        Map<String, String> a = baselineRow("A1", "a@example.invalid");
        Map<String, String> b = baselineRow("B1", "b@example.invalid");
        UUID empA = UUID.randomUUID();
        UUID empB = UUID.randomUUID();
        stubEmployees(
                withManager(
                        employeeRow(empA, "Alpha", "INTERNAL", "CA", null, "a@example.invalid", "STR1", true, "A1"),
                        empB),
                withManager(
                        employeeRow(empB, "Beta", "INTERNAL", "CB", null, "b@example.invalid", "STR1", true, "B1"),
                        empA));

        IfcamSyncService.Reconciliation rec = service.reconcile(List.of(stored(a), stored(b)), ref);

        assertThat(rec.issues()).extracting(IfcamSyncService.Issue::code).contains("MANAGER_CYCLE");
        assertThat(rec.rows().getFirst().get("ManagerExternalId#")).isEmpty();
    }

    @Test
    void reconcileMatchesPiforRulesAndDetectsDuplicateLinks() {
        when(jdbc.query(contains("pifor_applicability_rules"), any(RowMapper.class)))
                .thenReturn(List.of(new PiforRuleMatcher.Rule(1, "KLx_Int", "BU", ".*", "grp", List.of("GRA"))));
        Map<String, String> row1 = baselineRow("DUP1", "dup@example.invalid");
        Map<String, String> row2 = baselineRow("DUP2", "dup@example.invalid");
        UUID employeeId = UUID.randomUUID();
        stubEmployees(
                employeeRow(employeeId, "Dup", "INTERNAL", "D1", null, "dup@example.invalid", "STR1", true, "DUP1"));

        IfcamSyncService.Reconciliation rec = service.reconcile(List.of(stored(row1), stored(row2)), ref);

        assertThat(rec.issues()).extracting(IfcamSyncService.Issue::code).contains("IDENTITY_CONFLICT");
        assertThat(rec.rows()).anyMatch(r -> r.get("OptionalField4#").contains("GRA"));
    }

    @Test
    void reconcileQuarantinesMissingCodeAndUnknownBuOnBaselineRow() {
        Map<String, String> baseline = baselineRow("BASE1", "base@example.invalid");
        UUID known = UUID.randomUUID();
        UUID noCode = UUID.randomUUID();
        stubEmployees(
                employeeRow(known, "Base", "INTERNAL", "B1", null, "base@example.invalid", null, true, "BASE1"),
                employeeRow(noCode, "No Code", "INTERNAL", null, null, "nocode@example.invalid", "STR1", true, null));

        IfcamSyncService.Reconciliation rec = service.reconcile(List.of(stored(baseline)), ref);

        assertThat(rec.issues()).extracting(IfcamSyncService.Issue::code).contains("UNKNOWN_BU", "MISSING_CODE");
    }

    @Test
    void runThrowsWhenBaselineMissing() {
        when(jdbc.queryForList(contains("pg_advisory_xact_lock"), eq(3_000_002L)))
                .thenReturn(List.of());
        when(jdbc.queryForList(contains("PREVIOUS_BASELINE"))).thenReturn(List.of());

        assertThatThrownBy(() -> service.run(UUID.randomUUID(), "TRAINING", "actor@x.invalid"))
                .isInstanceOf(DomainException.class)
                .extracting("code")
                .isEqualTo("ifcam-baseline-missing");
    }

    @Test
    void runCompletesSyncAndPersistsRun() throws Exception {
        UUID runId = UUID.randomUUID();
        UUID actorUser = UUID.randomUUID();
        Map<String, String> baseline = baselineRow("RUN1", "run@example.invalid");
        UUID employeeId = UUID.randomUUID();
        stubEmployees(
                employeeRow(employeeId, "Runner", "INTERNAL", "R1", null, "run@example.invalid", "STR1", true, "RUN1"));
        when(jdbc.queryForList(contains("pg_advisory_xact_lock"), eq(3_000_002L)))
                .thenReturn(List.of());
        when(jdbc.queryForList(contains("PREVIOUS_BASELINE")))
                .thenReturn(List.of(Map.of("id", baselineId, "label", "Prev")));
        when(store.load(baselineId)).thenReturn(List.of(stored(baseline)));
        when(store.createSnapshot(eq("GENERATED"), anyString(), eq(ref), eq(null), anyString()))
                .thenReturn(outputId);
        when(jdbc.query(contains("from ifcam_sync_runs r"), any(RowMapper.class), any()))
                .thenAnswer(runMapper(runId, actorUser));

        SyncRunDto dto = service.run(actorUser, "TRAINING", "runner@example.invalid");

        assertThat(dto).isNotNull();
        assertThat(dto.status()).isEqualTo("COMPLETED");
        verify(movements).applyDue("TRAINING");
        verify(store).insert(eq(outputId), any(), any(), eq("runner@example.invalid"));
        verify(auditTrail).record(any());
    }

    @Test
    void listGetLatestDetailAndExceptions() throws Exception {
        UUID runId = UUID.randomUUID();
        when(jdbc.queryForObject(contains("count(*) from ifcam_sync_runs"), eq(Long.class)))
                .thenReturn(1L);
        when(jdbc.query(contains("from ifcam_sync_runs r"), any(RowMapper.class), any(Integer.class), any(Long.class)))
                .thenAnswer(runMapper(runId, null));
        when(jdbc.query(contains("order by r.started_at desc limit 1"), any(RowMapper.class)))
                .thenAnswer(runMapper(runId, null));
        doAnswer(inv -> {
                    RowCallbackHandler h = inv.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.getString(1)).thenReturn("ADDED");
                    when(rs.getLong(2)).thenReturn(2L);
                    h.processRow(rs);
                    return null;
                })
                .when(jdbc)
                .query(contains("ifcam_change_lines where sync_run_id"), any(RowCallbackHandler.class), eq(runId));
        doAnswer(inv -> {
                    RowCallbackHandler h = inv.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.getString(1)).thenReturn("ABSENT_FROM_HR");
                    when(rs.getLong(2)).thenReturn(1L);
                    h.processRow(rs);
                    return null;
                })
                .when(jdbc)
                .query(
                        contains("ifcam_processing_exceptions where sync_run_id"),
                        any(RowCallbackHandler.class),
                        eq(runId));
        when(jdbc.query(
                        contains("from ifcam_processing_exceptions where sync_run_id = ? order"),
                        any(RowMapper.class),
                        eq(runId),
                        any(Integer.class)))
                .thenReturn(List.of());

        assertThat(service.list(0, 10).content()).hasSize(1);
        assertThatThrownBy(() -> service.get(runId)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(service.latest()).containsInstanceOf(SyncRunDto.class);
        when(jdbc.query(contains("order by r.started_at desc limit 1"), any(RowMapper.class)))
                .thenReturn(List.of());
        assertThat(service.latest()).isEmpty();
        assertThatThrownBy(() -> service.detail(runId)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(service.exceptions(runId, 10)).isEmpty();

        UUID missing = UUID.randomUUID();
        when(jdbc.query(contains("where r.id = ?"), any(RowMapper.class), eq(missing)))
                .thenReturn(List.of());
        assertThatThrownBy(() -> service.get(missing)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void changesFiltersAndCsvExports() throws Exception {
        UUID runId = UUID.randomUUID();
        when(jdbc.query(contains("where r.id = ?"), any(RowMapper.class), eq(runId)))
                .thenAnswer(runMapper(runId, null));
        when(jdbc.queryForObject(contains("from ifcam_change_lines"), eq(Long.class), any(Object[].class)))
                .thenReturn(1L);
        when(jdbc.query(contains("order by sort_order limit"), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());
        when(jdbc.query(contains("order by sort_order"), any(RowMapper.class), eq(runId)))
                .thenReturn(List.of(new IfcamFormat.Change("I1", "MODIFIED", "Code", "a", "b", 0)));
        Map<String, String> dirRow = IfcamFormat.emptyRow();
        dirRow.put("ExternalId", "I1");
        when(store.load(outputIdStatic())).thenReturn(List.of(new StoredRow(UUID.randomUUID(), 1, null, dirRow)));

        assertThat(service.changes(runId, " modified ", "Code", "i1", 0, 20).totalElements())
                .isEqualTo(1L);
        assertThat(new String(service.directoryCsv(runId), StandardCharsets.UTF_8))
                .contains("ExternalId");
        assertThat(new String(service.changeReportCsv(runId), StandardCharsets.UTF_8))
                .contains("Modified");
    }

    private void stubEmployees(EmployeeRow... rows) {
        doAnswer(invocation -> {
                    RowCallbackHandler handler = invocation.getArgument(1);
                    for (EmployeeRow row : rows) {
                        handler.processRow(employeeResultSet(row));
                    }
                    return null;
                })
                .when(jdbc)
                .query(contains("from employees e"), any(RowCallbackHandler.class));
    }

    private static Answer<Void> noOpCallback() {
        return invocation -> null;
    }

    private Answer<List<SyncRunDto>> runMapper(UUID runId, UUID actorUser) {
        return invocation -> {
            @SuppressWarnings("unchecked")
            RowMapper<SyncRunDto> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(syncRunRow(runId, actorUser), 0));
        };
    }

    private static ResultSet syncRunRow(UUID runId, UUID actorUser) throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject(1, UUID.class)).thenReturn(runId);
        when(rs.getObject(2, LocalDate.class)).thenReturn(LocalDate.of(2026, 6, 1));
        when(rs.getString(3)).thenReturn("COMPLETED");
        when(rs.getObject(4, UUID.class)).thenReturn(baselineIdStatic());
        when(rs.getString(5)).thenReturn("Prev");
        when(rs.getObject(6, UUID.class)).thenReturn(outputIdStatic());
        when(rs.getString(7)).thenReturn(actorUser == null ? null : "actor@example.invalid");
        when(rs.getTimestamp(8)).thenReturn(Timestamp.from(Instant.parse("2026-06-01T10:00:00Z")));
        when(rs.getTimestamp(9)).thenReturn(Timestamp.from(Instant.parse("2026-06-01T10:05:00Z")));
        when(rs.getInt(10)).thenReturn(1);
        when(rs.getInt(11)).thenReturn(0);
        when(rs.getInt(12)).thenReturn(0);
        when(rs.getInt(13)).thenReturn(0);
        when(rs.getInt(14)).thenReturn(0);
        when(rs.getInt(15)).thenReturn(1);
        when(rs.getInt(16)).thenReturn(0);
        when(rs.getString(17)).thenReturn("ok");
        return rs;
    }

    private static UUID baselineIdStatic() {
        return UUID.fromString("00000000-0000-0000-0000-000000000101");
    }

    private static UUID outputIdStatic() {
        return UUID.fromString("00000000-0000-0000-0000-000000000202");
    }

    private static StoredRow stored(Map<String, String> values) {
        return new StoredRow(UUID.randomUUID(), 1, null, values);
    }

    private static Map<String, String> baselineRow(String externalId, String email) {
        Map<String, String> row = IfcamFormat.emptyRow();
        row.put("ExternalId", externalId);
        row.put("Login", email);
        row.put("Mail", email);
        row.put("LastName", "Doe");
        row.put("FirstName", "Ann");
        return row;
    }

    private record EmployeeRow(
            UUID id,
            String fullName,
            String type,
            String internalCode,
            String externalCode,
            String emailKlx,
            String structure,
            boolean buSupported,
            String ifcamExternalId,
            UUID managerId,
            boolean active,
            LocalDate entry,
            LocalDate leave,
            String gender,
            LocalDate dob,
            String jobTitle,
            String role,
            String buName,
            String email,
            String clientEmail) {}

    private static EmployeeRow employeeRow(
            UUID id,
            String fullName,
            String type,
            String internalCode,
            String externalCode,
            String emailKlx,
            String structure,
            boolean buSupported,
            String ifcamExternalId) {
        return new EmployeeRow(
                id,
                fullName,
                type,
                internalCode,
                externalCode,
                emailKlx,
                structure,
                buSupported,
                ifcamExternalId,
                null,
                true,
                LocalDate.of(2020, 1, 1),
                null,
                "MALE",
                LocalDate.of(1990, 1, 1),
                "Engineer",
                "Dev",
                "BU",
                null,
                null);
    }

    private static EmployeeRow withManager(EmployeeRow base, UUID managerId) {
        return new EmployeeRow(
                base.id,
                base.fullName,
                base.type,
                base.internalCode,
                base.externalCode,
                base.emailKlx,
                base.structure,
                base.buSupported,
                base.ifcamExternalId,
                managerId,
                base.active,
                base.entry,
                base.leave,
                base.gender,
                base.dob,
                base.jobTitle,
                base.role,
                base.buName,
                base.email,
                base.clientEmail);
    }

    private static ResultSet employeeResultSet(EmployeeRow row) throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject("id", UUID.class)).thenReturn(row.id);
        when(rs.getString("full_name")).thenReturn(row.fullName);
        when(rs.getString("employee_type")).thenReturn(row.type);
        when(rs.getString("internal_klx_code")).thenReturn(row.internalCode);
        when(rs.getString("external_klx_code")).thenReturn(row.externalCode);
        when(rs.getString("email_klx")).thenReturn(row.emailKlx);
        when(rs.getString("email")).thenReturn(row.email);
        when(rs.getString("client_email")).thenReturn(row.clientEmail);
        when(rs.getString("job_title")).thenReturn(row.jobTitle);
        when(rs.getString("hr_role")).thenReturn(row.role);
        when(rs.getObject("entry_date", LocalDate.class)).thenReturn(row.entry);
        when(rs.getObject("internalization_date", LocalDate.class)).thenReturn(null);
        when(rs.getObject("leave_date", LocalDate.class)).thenReturn(row.leave);
        when(rs.getBoolean("active")).thenReturn(row.active);
        when(rs.getString("gender")).thenReturn(row.gender);
        when(rs.getObject("date_of_birth", LocalDate.class)).thenReturn(row.dob);
        when(rs.getObject("manager_id", UUID.class)).thenReturn(row.managerId);
        when(rs.getString("canonical_name")).thenReturn(row.buName);
        when(rs.getObject("supported")).thenReturn(row.buSupported);
        when(rs.getBoolean("supported")).thenReturn(row.buSupported);
        when(rs.getString("ifcam_structure_external_id")).thenReturn(row.structure);
        when(rs.getString("ifcam_external_id")).thenReturn(row.ifcamExternalId);
        return rs;
    }
}
