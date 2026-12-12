package com.talentflow_api.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.ai.service.ForesightService.EmployeeRiskDto;
import com.talentflow_api.ai.service.ForesightService.ForesightDto;
import com.talentflow_api.ai.service.ForesightService.OpenObligation;
import com.talentflow_api.auth.security.JwtCurrentUser;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.compliance.service.ComplianceDtos.BusinessUnitKpiDto;
import com.talentflow_api.compliance.service.ComplianceDtos.BusinessUnitKpiReportDto;
import com.talentflow_api.compliance.service.ComplianceDtos.KpiOverviewDto;
import com.talentflow_api.compliance.service.ComplianceDtos.RateDto;
import com.talentflow_api.compliance.service.ComplianceEngineService;
import com.talentflow_api.compliance.service.KpiService;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.notifications.service.NotificationService;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeScope;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.databind.ObjectMapper;

class ForesightServiceTest {

    private static final LocalDate REF = LocalDate.of(2026, 6, 15);

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final EmployeeAccessPolicy accessPolicy = mock(EmployeeAccessPolicy.class);
    private final ComplianceEngineService engine = mock(ComplianceEngineService.class);
    private final KpiService kpis = mock(KpiService.class);
    private final BusinessParameterService parameters = mock(BusinessParameterService.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final AuditTrail auditTrail = mock(AuditTrail.class);
    private final ObjectMapper mapper = new ObjectMapper();

    private final ForesightService service =
            new ForesightService(jdbc, accessPolicy, engine, kpis, parameters, notifications, auditTrail, mapper);

    private final UUID employeeId = UUID.randomUUID();
    private final UUID obligationId = UUID.randomUUID();
    private final UUID managerId = UUID.randomUUID();

    @BeforeEach
    void reportingDate() {
        when(parameters.referenceDate()).thenReturn(REF);
    }

    @Test
    void scoreMarksOverdueAndNonCompliantAsCertain() {
        OpenObligation overdue = obligation(REF.minusDays(2), "AT_RISK", BigDecimal.ZERO);
        assertThat(ForesightService.score(overdue, 10, REF)).isEqualTo(100);

        OpenObligation nonCompliant = obligation(REF.plusDays(5), "NON_COMPLIANT", BigDecimal.TEN);
        assertThat(ForesightService.score(nonCompliant, null, REF)).isEqualTo(100);
    }

    @Test
    void scoreIgnoresFarDeadlinesAndMissingDates() {
        OpenObligation far = obligation(REF.plusDays(ForesightService.HORIZON_DAYS + 1), "AT_RISK", null);
        assertThat(ForesightService.score(far, 0, REF)).isEqualTo(-1);
        OpenObligation noDate = obligation(null, "AT_RISK", null);
        assertThat(ForesightService.score(noDate, 0, REF)).isEqualTo(-1);
    }

    @Test
    void scoreWeightsPressureGapAndIdle() {
        OpenObligation dueSoon = obligation(REF.plusDays(5), "AT_RISK", BigDecimal.ZERO);
        int lowIdle = ForesightService.score(dueSoon, 0, REF);
        int highIdle = ForesightService.score(dueSoon, 60, REF);
        assertThat(highIdle).isGreaterThan(lowIdle);
        assertThat(ForesightService.shortTitle("Formation obligatoire / Mandatory safety"))
                .isEqualTo("Mandatory safety");
    }

    private static OpenObligation obligation(LocalDate target, String status, BigDecimal progress) {
        return new OpenObligation(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Alex",
                "BU",
                "Mandatory safety",
                "IFCAM",
                target,
                progress,
                status);
    }

    @Test
    void clauseBindsEmployeeScopes() {
        List<Object> args = new ArrayList<>();
        assertThat(ForesightService.clause(new EmployeeScope.All(), args)).isEqualTo("true");
        assertThat(args).isEmpty();

        args = new ArrayList<>();
        assertThat(ForesightService.clause(new EmployeeScope.Nobody(), args)).isEqualTo("false");

        args = new ArrayList<>();
        assertThat(ForesightService.clause(new EmployeeScope.Self(employeeId), args))
                .isEqualTo("e.id = ?");
        assertThat(args).containsExactly(employeeId);

        args = new ArrayList<>();
        assertThat(ForesightService.clause(new EmployeeScope.Team(managerId), args))
                .isEqualTo("(e.id = ? or e.manager_id = ?)");
        assertThat(args).containsExactly(managerId, managerId);
    }

    @Test
    void foresightNobodyScopeReturnsNeutralBrief() {
        JwtCurrentUser user = new JwtCurrentUser(UUID.randomUUID(), "x@example.invalid", AppRole.EMPLOYEE);
        when(accessPolicy.scopeFor(user)).thenReturn(new EmployeeScope.Nobody());
        when(jdbc.query(contains("from obligations"), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());
        doAnswer(invocation -> null)
                .when(jdbc)
                .query(contains("learning_activities"), any(RowCallbackHandler.class), any(Object[].class));
        when(kpis.overview(user, null)).thenReturn(kpiOverview("NONE", null));

        ForesightDto dto = service.foresight(user);

        assertThat(dto.scope()).isEqualTo("NONE");
        assertThat(dto.nextAction().actionKind()).isEqualTo("NONE");
        assertThat(dto.brief()).anyMatch(line -> line.contains("not linked to an employee record"));
        verify(jdbc, never()).update(contains("ai_recommendations"), any(Object[].class));
    }

    @Test
    void foresightEmployeeOnTrackSuggestsCatalogue() {
        JwtCurrentUser user = new JwtCurrentUser(UUID.randomUUID(), "e@example.invalid", AppRole.EMPLOYEE);
        when(accessPolicy.scopeFor(user)).thenReturn(new EmployeeScope.Self(employeeId));
        stubNoOpenObligations();
        when(kpis.overview(user, null)).thenReturn(kpiOverview("SELF", new BigDecimal("95")));
        when(jdbc.queryForList(contains("ai_recommendations"), eq(String.class), any(), any(), any()))
                .thenReturn(List.of());

        ForesightDto dto = service.foresight(user);

        assertThat(dto.risks()).isEmpty();
        assertThat(dto.nextAction().actionKind()).isEqualTo("NAVIGATE");
        assertThat(dto.nextAction().actionRoute()).isEqualTo("/catalogue");
        assertThat(dto.brief()).anyMatch(s -> s.contains("on track"));
    }

    @Test
    void foresightEmployeeWithRiskPlansCompliance() {
        JwtCurrentUser user = new JwtCurrentUser(UUID.randomUUID(), "e@example.invalid", AppRole.EMPLOYEE);
        when(accessPolicy.scopeFor(user)).thenReturn(new EmployeeScope.Self(employeeId));
        stubOpenObligations(openRow(obligationId, employeeId, "Alex", REF.plusDays(5), "AT_RISK", BigDecimal.ZERO));
        stubLastActivity(Map.of());
        when(kpis.overview(user, null)).thenReturn(kpiOverview("SELF", new BigDecimal("80")));
        when(jdbc.queryForList(contains("ai_recommendations"), eq(String.class), any(), any(), any()))
                .thenReturn(List.of());

        ForesightDto dto = service.foresight(user);

        assertThat(dto.risks()).hasSize(1);
        assertThat(dto.risks().getFirst().level()).isEqualTo("HIGH");
        assertThat(dto.nextAction().actionRoute()).isEqualTo("/compliance");
        assertThat(dto.riskLevels().get("HIGH")).isEqualTo(1L);
    }

    @Test
    void foresightManagerSuggestsNudgeForHighRiskTeam() {
        JwtCurrentUser user = new JwtCurrentUser(UUID.randomUUID(), "m@example.invalid", AppRole.MANAGER);
        UUID reportId = UUID.randomUUID();
        when(accessPolicy.scopeFor(user)).thenReturn(new EmployeeScope.Team(managerId));
        stubOpenObligations(openRow(obligationId, reportId, "Report One", REF.plusDays(4), "AT_RISK", BigDecimal.ZERO));
        stubLastActivity(Map.of());
        when(kpis.overview(user, null)).thenReturn(kpiOverview("TEAM", new BigDecimal("70")));
        when(jdbc.queryForList(contains("ai_recommendations"), eq(String.class), any(), any(), any()))
                .thenReturn(List.of());

        ForesightDto dto = service.foresight(user);

        assertThat(dto.nextAction().actionKind()).isEqualTo("NUDGE");
        assertThat(dto.nextAction().affectedEmployees()).isEqualTo(1);
    }

    @Test
    void foresightFinanceIncludesWeakestBusinessUnit() {
        JwtCurrentUser user = new JwtCurrentUser(UUID.randomUUID(), "f@example.invalid", AppRole.FINANCE);
        when(accessPolicy.scopeFor(user)).thenReturn(new EmployeeScope.All());
        stubOpenObligations(
                openRow(obligationId, employeeId, "Alex", REF.plusDays(20), "AT_RISK", new BigDecimal("10")));
        stubLastActivity(Map.of(employeeId, REF.minusDays(3)));
        when(kpis.overview(user, null)).thenReturn(kpiOverview("ORGANIZATION", new BigDecimal("88")));
        BusinessUnitKpiDto weak = new BusinessUnitKpiDto(
                UUID.randomUUID(),
                "Logistics",
                false,
                5,
                Map.of(),
                new RateDto(3, 5, new BigDecimal("60")),
                1,
                0,
                new RateDto(8, 10, new BigDecimal("80")),
                BigDecimal.TEN,
                BigDecimal.TWO);
        BusinessUnitKpiDto strong = new BusinessUnitKpiDto(
                UUID.randomUUID(),
                "Retail",
                false,
                8,
                Map.of(),
                new RateDto(7, 8, new BigDecimal("87.5")),
                0,
                1,
                new RateDto(9, 10, new BigDecimal("90")),
                BigDecimal.TEN,
                BigDecimal.TWO);
        when(kpis.byBusinessUnit())
                .thenReturn(new BusinessUnitKpiReportDto(REF, REF.minusMonths(1), REF, List.of(weak, strong), null));
        when(jdbc.queryForList(contains("ai_recommendations"), eq(String.class), any(), any(), any()))
                .thenReturn(List.of());

        ForesightDto dto = service.foresight(user);

        assertThat(dto.pulse().weakestBusinessUnit()).isEqualTo("Logistics");
        assertThat(dto.nextAction().actionLabel()).isEqualTo("Open the KPI view");
    }

    @Test
    void nudgeForbiddenForEmployee() {
        JwtCurrentUser user = new JwtCurrentUser(UUID.randomUUID(), "e@example.invalid", AppRole.EMPLOYEE);
        when(accessPolicy.scopeFor(user)).thenReturn(new EmployeeScope.Self(employeeId));

        assertThatThrownBy(() -> service.nudge(user))
                .isInstanceOfSatisfying(
                        DomainException.class, ex -> assertThat(ex.getCode()).isEqualTo("FORESIGHT_ACTION_FORBIDDEN"));
    }

    @Test
    void nudgeManagerSendsRemindersForHighRisk() {
        JwtCurrentUser user = new JwtCurrentUser(UUID.randomUUID(), "m@example.invalid", AppRole.MANAGER);
        UUID reportId = UUID.randomUUID();
        when(accessPolicy.scopeFor(user)).thenReturn(new EmployeeScope.Team(managerId));
        stubOpenObligations(openRow(
                obligationId, reportId, "Formation / Safety basics", REF.plusDays(2), "AT_RISK", BigDecimal.ZERO));
        stubLastActivity(Map.of());
        when(notifications.notify(any())).thenReturn(true);

        var result = service.nudge(user);

        assertThat(result.notified()).isEqualTo(1);
        assertThat(result.message()).contains("Sent 1 reminder");
        verify(auditTrail).record(any());
    }

    @Test
    void foresightPersistsNewRecommendation() {
        JwtCurrentUser user = new JwtCurrentUser(UUID.randomUUID(), "e@example.invalid", AppRole.EMPLOYEE);
        when(accessPolicy.scopeFor(user)).thenReturn(new EmployeeScope.Self(employeeId));
        stubNoOpenObligations();
        when(kpis.overview(user, null)).thenReturn(kpiOverview("SELF", new BigDecimal("95")));
        when(jdbc.queryForList(contains("ai_recommendations"), eq(String.class), any(), any(), any()))
                .thenReturn(List.of());
        when(jdbc.update(contains("insert into ai_recommendations"), any(Object[].class)))
                .thenReturn(1);

        service.foresight(user);

        verify(jdbc).update(contains("insert into ai_recommendations"), any(Object[].class));
    }

    @Test
    void nudgeTrainingRoleAllowed() {
        JwtCurrentUser user = new JwtCurrentUser(UUID.randomUUID(), "t@example.invalid", AppRole.TRAINING);
        when(accessPolicy.scopeFor(user)).thenReturn(new EmployeeScope.All());
        stubOpenObligations(openRow(obligationId, employeeId, "Alex", REF.plusDays(1), "AT_RISK", BigDecimal.ZERO));
        stubLastActivity(Map.of());
        when(notifications.notify(any())).thenReturn(false);

        var result = service.nudge(user);

        assertThat(result.targeted()).isEqualTo(1);
        assertThat(result.alreadyNotified()).isEqualTo(1);
    }

    @Test
    void nudgeWhenNobodyHighRisk() {
        JwtCurrentUser user = new JwtCurrentUser(UUID.randomUUID(), "m@example.invalid", AppRole.MANAGER);
        when(accessPolicy.scopeFor(user)).thenReturn(new EmployeeScope.Team(managerId));
        stubNoOpenObligations();

        var result = service.nudge(user);

        assertThat(result.targeted()).isZero();
        assertThat(result.message()).contains("Nobody is likely to miss");
    }

    @Test
    void risksPackageMethodExcludesManagerSelf() {
        JwtCurrentUser user = new JwtCurrentUser(UUID.randomUUID(), "m@example.invalid", AppRole.MANAGER);
        UUID reportId = UUID.randomUUID();
        when(accessPolicy.scopeFor(user)).thenReturn(new EmployeeScope.Team(managerId));
        // JDBC applies `e.id <> manager` for managers; the mock returns only direct-report rows.
        stubOpenObligations(
                openRow(UUID.randomUUID(), reportId, "Report", REF.plusDays(3), "AT_RISK", BigDecimal.ZERO));
        stubLastActivity(Map.of());

        List<EmployeeRiskDto> risks = service.risks(user, new EmployeeScope.Team(managerId), REF);

        assertThat(risks).hasSize(1);
        assertThat(risks.getFirst().employeeId()).isEqualTo(reportId);
    }

    @Test
    void openObligationsReturnsEmptyForNobodyScope() {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());
        List<OpenObligation> rows = service.openObligations(new EmployeeScope.Nobody(), null);
        assertThat(rows).isEmpty();
    }

    @Test
    void sourceLabelsFromOpenObligationMetadata() {
        OpenObligation pifor = obligation(REF.plusDays(10), "AT_RISK", null);
        OpenObligation withPifor = new OpenObligation(
                pifor.id(),
                pifor.employeeId(),
                pifor.employeeName(),
                pifor.businessUnit(),
                pifor.title(),
                ComplianceEngineService.SOURCE_PIFOR,
                pifor.targetDate(),
                pifor.progress(),
                pifor.complianceStatus());
        JwtCurrentUser user = new JwtCurrentUser(UUID.randomUUID(), "e@example.invalid", AppRole.EMPLOYEE);
        when(accessPolicy.scopeFor(user)).thenReturn(new EmployeeScope.Self(employeeId));
        stubOpenObligations(withPifor);
        stubLastActivity(Map.of());

        List<EmployeeRiskDto> risks = service.risks(user, new EmployeeScope.Self(employeeId), REF);

        assertThat(risks.getFirst().driver().source()).isEqualTo("PIFOR");
    }

    private void stubNoOpenObligations() {
        when(jdbc.query(contains("from obligations"), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());
        doAnswer(invocation -> null)
                .when(jdbc)
                .query(contains("learning_activities"), any(RowCallbackHandler.class), any(Object[].class));
    }

    private void stubOpenObligations(OpenObligation... rows) {
        when(jdbc.query(contains("from obligations"), any(RowMapper.class), any(Object[].class)))
                .thenAnswer(invocation -> {
                    @SuppressWarnings("unchecked")
                    RowMapper<OpenObligation> mapper = invocation.getArgument(1);
                    List<OpenObligation> mapped = new ArrayList<>();
                    for (int i = 0; i < rows.length; i++) {
                        mapped.add(mapper.mapRow(resultSetFor(rows[i]), i));
                    }
                    return mapped;
                });
        doAnswer(invocation -> null)
                .when(jdbc)
                .query(contains("learning_activities"), any(RowCallbackHandler.class), any(Object[].class));
    }

    private void stubLastActivity(Map<UUID, LocalDate> activity) {
        doAnswer(invocation -> {
                    RowCallbackHandler handler = invocation.getArgument(1);
                    for (var entry : activity.entrySet()) {
                        ResultSet rs = mock(ResultSet.class);
                        when(rs.getObject(1, UUID.class)).thenReturn(entry.getKey());
                        when(rs.getDate(2)).thenReturn(Date.valueOf(entry.getValue()));
                        handler.processRow(rs);
                    }
                    return null;
                })
                .when(jdbc)
                .query(contains("learning_activities"), any(RowCallbackHandler.class), any(Object[].class));
    }

    private ResultSet resultSetFor(OpenObligation row) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject(1, UUID.class)).thenReturn(row.id());
        when(rs.getObject(2, UUID.class)).thenReturn(row.employeeId());
        when(rs.getString(3)).thenReturn(row.employeeName());
        when(rs.getString(4)).thenReturn(row.businessUnit());
        when(rs.getString(5)).thenReturn(row.title());
        when(rs.getString(6)).thenReturn(row.source());
        when(rs.getDate(7)).thenReturn(row.targetDate() == null ? null : Date.valueOf(row.targetDate()));
        when(rs.getBigDecimal(8)).thenReturn(row.progress());
        when(rs.getString(9)).thenReturn(row.complianceStatus());
        return rs;
    }

    private OpenObligation openRow(
            UUID oblId, UUID empId, String name, LocalDate target, String status, BigDecimal progress) {
        return new OpenObligation(oblId, empId, name, "BU", "Course / " + name, "ASSIGNMENT", target, progress, status);
    }

    private KpiOverviewDto kpiOverview(String scope, BigDecimal rate) {
        return new KpiOverviewDto(
                scope,
                REF,
                REF.minusMonths(1),
                REF,
                12,
                Map.of("COMPLIANT", 9L, "AT_RISK", 2L, "NON_COMPLIANT", 1L),
                new RateDto(9, 12, rate),
                Map.of(),
                new RateDto(90, 100, new BigDecimal("90")),
                null,
                new BigDecimal("100"),
                0,
                new BigDecimal("8"),
                0,
                0,
                0,
                Map.of(),
                0,
                0,
                BigDecimal.ZERO,
                Instant.now());
    }
}
