package com.talentflow_api.compliance.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.compliance.domain.ComplianceStatus;
import com.talentflow_api.compliance.service.ComplianceEngineService.CertRow;
import com.talentflow_api.compliance.service.ComplianceEngineService.CourseRow;
import com.talentflow_api.compliance.service.ComplianceEngineService.RecomputeResult;
import com.talentflow_api.compliance.service.ComplianceRules.Evidence;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.config.service.BusinessParameterService.ComplianceParameters;
import java.math.BigDecimal;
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
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;

class ComplianceEngineServiceTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final BusinessParameterService parameters = mock(BusinessParameterService.class);
    private final AuditTrail auditTrail = mock(AuditTrail.class);
    private final ComplianceEngineService service = new ComplianceEngineService(jdbc, parameters, auditTrail);

    private final LocalDate reference = LocalDate.of(2026, 6, 1);
    private final ComplianceParameters complianceParams =
            new ComplianceParameters(reference, new BigDecimal("4"), 30, 60, 90, 180);

    @BeforeEach
    void complianceDefaults() {
        when(parameters.referenceDate()).thenReturn(reference);
        when(parameters.complianceParameters()).thenReturn(complianceParams);
        lenient().when(jdbc.queryForList(anyString(), eq(3_000_001L))).thenReturn(List.of());
        lenient()
                .when(jdbc.batchUpdate(anyString(), anyList(), any(int[].class)))
                .thenReturn(new int[0]);
        lenient().when(jdbc.update(anyString(), any(Object[].class))).thenReturn(0);
        lenient()
                .when(jdbc.query(contains("pifor_applicability_rules"), any(RowMapper.class)))
                .thenReturn(List.of());
        lenient()
                .doAnswer(invocation -> null)
                .when(jdbc)
                .query(contains("pifor_course_mappings"), any(RowCallbackHandler.class));
        lenient()
                .doAnswer(invocation -> null)
                .when(jdbc)
                .query(contains("from courses c"), any(RowCallbackHandler.class));
        lenient()
                .doAnswer(invocation -> null)
                .when(jdbc)
                .query(contains("learning_activities"), any(RowCallbackHandler.class));
        lenient()
                .doAnswer(invocation -> null)
                .when(jdbc)
                .query(contains("training_assignments"), any(RowCallbackHandler.class));
        lenient()
                .when(jdbc.query(contains("from certifications"), any(RowMapper.class)))
                .thenReturn(List.of());
        lenient()
                .when(jdbc.query(contains("from employees e"), any(RowMapper.class)))
                .thenReturn(List.of());
    }

    @Test
    void matchesByCourseIdOrProviderContentId() {
        UUID courseId = UUID.randomUUID();
        CourseRow course = new CourseRow(courseId, BigDecimal.ONE, "IFCAM", "CNT-1");
        ComplianceEngineService.ActivityRow byId = new ComplianceEngineService.ActivityRow(
                UUID.randomUUID(), courseId, "IFCAM", "other", new Evidence(false, null, null, null), null);
        ComplianceEngineService.ActivityRow byContent = new ComplianceEngineService.ActivityRow(
                UUID.randomUUID(), null, "IFCAM", "CNT-1", new Evidence(false, null, null, null), null);
        ComplianceEngineService.ActivityRow miss = new ComplianceEngineService.ActivityRow(
                UUID.randomUUID(), null, "COURSERA", "CNT-1", new Evidence(false, null, null, null), null);

        assertThat(ComplianceEngineService.matches(byId, course)).isTrue();
        assertThat(ComplianceEngineService.matches(byContent, course)).isTrue();
        assertThat(ComplianceEngineService.matches(miss, course)).isFalse();
        assertThat(ComplianceEngineService.matches(byId, null)).isFalse();
    }

    @Test
    void countsAsCertificationObligationExcludesInvalidOrSuperseded() {
        UUID certId = UUID.randomUUID();
        UUID replacementId = UUID.randomUUID();
        LocalDate expiry = reference.plusMonths(2);
        CertRow valid = new CertRow(certId, UUID.randomUUID(), expiry, true, "VALIDATED", null, null);
        CertRow notValidated = new CertRow(certId, UUID.randomUUID(), expiry, true, "PENDING", null, null);
        CertRow futureValidation = new CertRow(
                certId, UUID.randomUUID(), expiry, true, "VALIDATED", Instant.parse("2026-07-01T00:00:00Z"), null);
        CertRow replaced = new CertRow(certId, UUID.randomUUID(), expiry, true, "VALIDATED", null, null);
        CertRow renewal =
                new CertRow(replacementId, UUID.randomUUID(), expiry.plusYears(1), true, "VALIDATED", null, certId);

        assertThat(ComplianceEngineService.countsAsCertificationObligation(valid, List.of(valid), reference))
                .isTrue();
        assertThat(ComplianceEngineService.countsAsCertificationObligation(
                        notValidated, List.of(notValidated), reference))
                .isFalse();
        assertThat(ComplianceEngineService.countsAsCertificationObligation(
                        futureValidation, List.of(futureValidation), reference))
                .isFalse();
        assertThat(ComplianceEngineService.countsAsCertificationObligation(
                        replaced, List.of(replaced, renewal), reference))
                .isFalse();
    }

    @Test
    void draftOfferTargetKeepsEarliestDate() {
        ComplianceEngineService.Draft draft = new ComplianceEngineService.Draft(UUID.randomUUID());
        draft.offerTarget(LocalDate.of(2026, 5, 1));
        draft.offerTarget(LocalDate.of(2026, 7, 1));
        draft.offerTarget(null);
        assertThat(draft.targetDate).isEqualTo(LocalDate.of(2026, 5, 1));
    }

    @Test
    void loadEvidenceReturnsEmptyForEmptyEmployeeFilter() {
        assertThat(ComplianceEngineService.loadEvidence(jdbc, List.of())).isEmpty();
        verify(jdbc, never()).query(anyString(), any(RowCallbackHandler.class));
    }

    @Test
    void loadEvidenceGroupsRowsByEmployee() throws SQLException {
        UUID employeeId = UUID.randomUUID();
        doAnswer(invocation -> {
                    RowCallbackHandler handler = invocation.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.next()).thenReturn(true, false);
                    when(rs.getObject(1, UUID.class)).thenReturn(employeeId);
                    when(rs.getObject(2, UUID.class)).thenReturn(UUID.randomUUID());
                    when(rs.getString(3)).thenReturn("IFCAM");
                    when(rs.getString(4)).thenReturn("C-1");
                    when(rs.getBoolean(5)).thenReturn(true);
                    when(rs.getTimestamp(6)).thenReturn(Timestamp.from(Instant.parse("2026-01-15T00:00:00Z")));
                    when(rs.getTimestamp(7)).thenReturn(null);
                    when(rs.getObject(8, LocalDate.class)).thenReturn(null);
                    when(rs.getBigDecimal(9)).thenReturn(new BigDecimal("100"));
                    when(rs.getObject(10, LocalDate.class)).thenReturn(null);
                    handler.processRow(rs);
                    return null;
                })
                .when(jdbc)
                .query(contains("learning_activities"), any(RowCallbackHandler.class));

        Map<UUID, List<ComplianceEngineService.ActivityRow>> grouped = ComplianceEngineService.loadEvidence(jdbc, null);

        assertThat(grouped).containsKey(employeeId);
        assertThat(grouped.get(employeeId)).hasSize(1);
        assertThat(grouped.get(employeeId).getFirst().evidence().completed()).isTrue();
    }

    @Test
    void ensureCurrentRecomputesWhenStatusesAreMissingOrStale() {
        ComplianceEngineService spy = spy(service);
        RecomputeResult stub = new RecomputeResult(reference, 0, 0, Map.of(), Map.of(), Map.of(), 0, Instant.now(), 1);
        doReturn(stub).when(spy).recompute(null);
        when(jdbc.queryForObject(contains("reference_date <>"), eq(Long.class), any()))
                .thenReturn(2L);
        when(jdbc.queryForObject(contains("employee_compliance_statuses"), eq(Long.class)))
                .thenReturn(5L);
        when(jdbc.queryForObject(contains("from employees"), eq(Long.class))).thenReturn(5L);

        spy.ensureCurrent();

        verify(spy).recompute(null);
    }

    @Test
    void ensureCurrentSkipsWhenDataIsCurrent() {
        ComplianceEngineService spy = spy(service);
        when(jdbc.queryForObject(contains("reference_date <>"), eq(Long.class), any()))
                .thenReturn(0L);
        when(jdbc.queryForObject(contains("employee_compliance_statuses"), eq(Long.class)))
                .thenReturn(10L);
        when(jdbc.queryForObject(contains("from employees"), eq(Long.class))).thenReturn(10L);

        spy.ensureCurrent();

        verify(spy, never()).recompute(any());
    }

    @Test
    void recomputePersistsRollUpsForUnsupportedBusinessUnit() throws SQLException {
        UUID employeeId = UUID.randomUUID();
        when(jdbc.query(contains("from employees e"), any(RowMapper.class))).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            RowMapper<Object> mapper = invocation.getArgument(1);
            ResultSet rs = employeeResultSet(
                    employeeId,
                    "INTERNAL",
                    "Developer",
                    LocalDate.of(2020, 1, 1),
                    null,
                    null,
                    true,
                    "Unknown BU",
                    false);
            return List.of(mapper.mapRow(rs, 0));
        });

        RecomputeResult result = service.recompute(null);

        assertThat(result.activeEmployees()).isEqualTo(1);
        assertThat(result.diagnostics()).isEqualTo(1);
        assertThat(result.obligations()).isZero();
        verify(auditTrail, never()).record(any());
    }

    @Test
    void recomputeRecordsAuditWhenActorProvided() {
        RecomputeResult result = service.recompute("TRAINING");

        assertThat(result.referenceDate()).isEqualTo(reference);
        verify(auditTrail).record(any());
    }

    @Test
    void recomputeBuildsTrainingObligationForEligibleEmployee() throws SQLException {
        UUID employeeId = UUID.randomUUID();
        UUID courseId = UUID.randomUUID();
        String piforCode = "GRTASA";
        when(jdbc.query(contains("pifor_applicability_rules"), any(RowMapper.class)))
                .thenReturn(List.of(
                        new PiforRuleMatcher.Rule(60, "KLx_Int", null, ".*", "Operational", List.of(piforCode))));
        doAnswer(invocation -> {
                    RowCallbackHandler handler = invocation.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.next()).thenReturn(true, false);
                    when(rs.getString(1)).thenReturn(piforCode);
                    when(rs.getObject(2, UUID.class)).thenReturn(courseId);
                    when(rs.getString(3)).thenReturn("FOR-1");
                    when(rs.getInt(4)).thenReturn(90);
                    handler.processRow(rs);
                    return null;
                })
                .when(jdbc)
                .query(contains("pifor_course_mappings"), any(RowCallbackHandler.class));
        doAnswer(invocation -> {
                    RowCallbackHandler handler = invocation.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.next()).thenReturn(true, false);
                    when(rs.getObject(1, UUID.class)).thenReturn(courseId);
                    when(rs.getBigDecimal(2)).thenReturn(new BigDecimal("2"));
                    when(rs.getString(3)).thenReturn("IFCAM");
                    when(rs.getString(4)).thenReturn("FOR-1-EN");
                    handler.processRow(rs);
                    return null;
                })
                .when(jdbc)
                .query(contains("from courses c"), any(RowCallbackHandler.class));
        when(jdbc.query(contains("from employees e"), any(RowMapper.class))).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            RowMapper<Object> mapper = invocation.getArgument(1);
            ResultSet rs = employeeResultSet(
                    employeeId,
                    "INTERNAL",
                    "Developer",
                    LocalDate.of(2020, 1, 1),
                    LocalDate.of(2021, 1, 1),
                    null,
                    true,
                    "LCL",
                    true);
            return List.of(mapper.mapRow(rs, 0));
        });

        RecomputeResult result = service.recompute(null);

        assertThat(result.activeEmployees()).isEqualTo(1);
        assertThat(result.obligations()).isEqualTo(1);
        assertThat(result.obligationsBySource()).containsKey(ComplianceEngineService.SOURCE_PIFOR);
        ArgumentCaptor<List<Object[]>> trainingCaptor = ArgumentCaptor.forClass(List.class);
        verify(jdbc, atLeastOnce())
                .batchUpdate(contains("insert into obligations"), trainingCaptor.capture(), any(int[].class));
        assertThat(trainingCaptor.getAllValues()).isNotEmpty();
        assertThat(result.obligationsByStatus()).containsKey(ComplianceStatus.NON_COMPLIANT);
    }

    private static ResultSet employeeResultSet(
            UUID id,
            String employeeType,
            String role,
            LocalDate entry,
            LocalDate internalization,
            LocalDate leave,
            boolean active,
            String buName,
            boolean buSupported)
            throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject("id", UUID.class)).thenReturn(id);
        when(rs.getString("employee_type")).thenReturn(employeeType);
        when(rs.getString("hr_role")).thenReturn(role);
        when(rs.getObject("entry_date", LocalDate.class)).thenReturn(entry);
        when(rs.getObject("internalization_date", LocalDate.class)).thenReturn(internalization);
        when(rs.getObject("leave_date", LocalDate.class)).thenReturn(leave);
        when(rs.getBoolean("active")).thenReturn(active);
        when(rs.getString("canonical_name")).thenReturn(buName);
        when(rs.getObject("supported")).thenReturn(buSupported);
        return rs;
    }
}
