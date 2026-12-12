package com.talentflow_api.compliance.service;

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

import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.compliance.service.ComplianceDtos.EmployeeComplianceSummaryDto;
import com.talentflow_api.compliance.service.ComplianceQueryService.ObligationFilter;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeScope;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;

class ComplianceQueryServiceTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final EmployeeAccessPolicy accessPolicy = mock(EmployeeAccessPolicy.class);
    private final ComplianceEngineService engine = mock(ComplianceEngineService.class);
    private final BusinessParameterService parameters = mock(BusinessParameterService.class);
    private final ComplianceQueryService service = new ComplianceQueryService(jdbc, accessPolicy, engine, parameters);

    private final UUID employeeId = UUID.randomUUID();
    private final UUID obligationId = UUID.randomUUID();
    private final LocalDate reference = LocalDate.of(2026, 6, 1);

    @BeforeEach
    void scopeAndReference() {
        when(parameters.referenceDate()).thenReturn(reference);
        when(accessPolicy.scopeFor(any())).thenReturn(new EmployeeScope.All());
    }

    @Test
    void csvCellEscapesFormulaPrefixAndQuotes() {
        assertThat(ComplianceQueryService.csvCell(null)).isEmpty();
        assertThat(ComplianceQueryService.csvCell("=SUM(1)")).isEqualTo("'=SUM(1)");
        assertThat(ComplianceQueryService.csvCell("a,b")).isEqualTo("\"a,b\"");
        assertThat(ComplianceQueryService.csvCell("line\nbreak")).isEqualTo("\"line\nbreak\"");
    }

    @Test
    void obligationsCsvRejectsFinanceRole() {
        assertThatThrownBy(
                        () -> service.obligationsCsv(financeUser(), new ObligationFilter(null, null, null, null, null)))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("Finance cannot export compliance obligations");
    }

    @Test
    void obligationsPaginatesAndEnsuresCurrentSnapshot() throws SQLException {
        when(jdbc.queryForObject(anyString(), eq(Long.class), any())).thenReturn(1L);
        when(jdbc.query(anyString(), any(RowMapper.class), any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(obligationRow(), 0));
        });

        var page = service.obligations(
                trainingUser(),
                new ObligationFilter("NON_COMPLIANT", ComplianceEngineService.SOURCE_PIFOR, null, null, "ada"),
                0,
                10);

        assertThat(page.totalElements()).isZero();
        assertThat(page.content()).isEmpty();
        verify(engine).ensureCurrent();
    }

    @Test
    void obligationsCsvExportsUtf8WithHeader() throws SQLException {
        doAnswer(invocation -> {
                    RowCallbackHandler handler = invocation.getArgument(1);
                    handler.processRow(obligationRow());
                    return null;
                })
                .when(jdbc)
                .query(anyString(), any(RowCallbackHandler.class), any(Object[].class));

        byte[] csv = service.obligationsCsv(trainingUser(), new ObligationFilter(null, null, null, null, null));

        assertThat(new String(csv)).startsWith("\uFEFFEmployee ID,");
        assertThat(new String(csv)).contains("Ada Lovelace");
        verify(engine).ensureCurrent();
    }

    @Test
    void employeeSummaryThrowsWhenEmployeeOutOfScope() {
        when(accessPolicy.scopeFor(any())).thenReturn(new EmployeeScope.Nobody());
        when(jdbc.query(anyString(), any(RowMapper.class), any())).thenReturn(List.of());

        assertThatThrownBy(() -> service.employeeSummary(trainingUser(), employeeId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void employeeSummaryAggregatesObligationsAndStatus() throws SQLException {
        when(jdbc.query(contains("from employees e"), any(RowMapper.class), any()))
                .thenAnswer(invocation -> {
                    @SuppressWarnings("unchecked")
                    RowMapper<?> mapper = invocation.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.getObject(1, UUID.class)).thenReturn(employeeId);
                    when(rs.getString(2)).thenReturn("Ada Lovelace");
                    when(rs.getString(3)).thenReturn("ada@example.invalid");
                    when(rs.getObject(4, UUID.class)).thenReturn(UUID.randomUUID());
                    when(rs.getString(5)).thenReturn("LCL");
                    return List.of(mapper.mapRow(rs, 0));
                });
        when(jdbc.query(contains("from obligations o"), any(RowMapper.class), eq(employeeId)))
                .thenAnswer(invocation -> {
                    @SuppressWarnings("unchecked")
                    RowMapper<?> mapper = invocation.getArgument(1);
                    return List.of(mapper.mapRow(obligationRow(), 0));
                });
        when(jdbc.queryForList(contains("employee_compliance_statuses"), eq(employeeId)))
                .thenReturn(List.of(java.util.Map.of(
                        "status",
                        "AT_RISK",
                        "eligibility_diagnostic",
                        "NO_PIFOR_RULE",
                        "pifor_target_group",
                        "g",
                        "pifor_rule_priority",
                        10,
                        "reference_date",
                        Date.valueOf(reference),
                        "calculated_at",
                        Timestamp.from(Instant.parse("2026-06-01T12:00:00Z")))));
        when(jdbc.query(contains("learning_path_assignments"), any(RowMapper.class), any()))
                .thenReturn(List.of());

        EmployeeComplianceSummaryDto summary = service.employeeSummary(trainingUser(), employeeId);

        assertThat(summary.employee().fullName()).isEqualTo("Ada Lovelace");
        assertThat(summary.state()).isEqualTo("AT_RISK");
        assertThat(summary.obligationCount()).isEqualTo(1);
        assertThat(summary.obligationsByStatus()).containsEntry("NON_COMPLIANT", 1L);
        verify(engine).ensureCurrent();
    }

    @Test
    void learningPathProgressReturnsEmptyWhenNoAssignments() {
        when(jdbc.query(contains("learning_path_assignments"), any(RowMapper.class), any()))
                .thenReturn(List.of());

        assertThat(service.learningPathProgress(trainingUser(), employeeId)).isEmpty();
    }

    @Test
    void piforRulesJoinsMappingsAndMatchCounts() {
        doAnswer(invocation -> null).when(jdbc).query(contains("pifor_course_mappings"), any(RowCallbackHandler.class));
        doAnswer(invocation -> null)
                .when(jdbc)
                .query(contains("employee_compliance_statuses"), any(RowCallbackHandler.class));
        when(jdbc.query(contains("pifor_applicability_rules"), any(RowMapper.class)))
                .thenReturn(List.of(
                        new PiforRuleMatcher.Rule(10, "KLx_Int", "LCL", ".*", "Operational", List.of("GRTASA"))));

        assertThat(service.piforRules()).hasSize(1);
        verify(engine).ensureCurrent();
    }

    private ResultSet obligationRow() throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject("id", UUID.class)).thenReturn(obligationId);
        when(rs.getObject("e_id", UUID.class)).thenReturn(employeeId);
        when(rs.getString("full_name")).thenReturn("Ada Lovelace");
        when(rs.getString("e_email")).thenReturn("ada@example.invalid");
        when(rs.getObject("bu_id", UUID.class)).thenReturn(UUID.randomUUID());
        when(rs.getString("bu_name")).thenReturn("LCL");
        when(rs.getString("kind")).thenReturn("TRAINING");
        when(rs.getString("sources")).thenReturn(ComplianceEngineService.SOURCE_PIFOR);
        when(rs.getObject("c_id", UUID.class)).thenReturn(UUID.randomUUID());
        when(rs.getString("course_code")).thenReturn("FOR-1");
        when(rs.getString("title")).thenReturn("Course");
        when(rs.getString("provider")).thenReturn("IFCAM");
        when(rs.getBigDecimal("duration_hours")).thenReturn(new BigDecimal("2"));
        when(rs.getObject("ce_id", UUID.class)).thenReturn(null);
        when(rs.getString("pifor_code")).thenReturn("GRTASA");
        when(rs.getString("target_group")).thenReturn("Operational");
        when(rs.getObject("target_date", LocalDate.class)).thenReturn(reference.minusDays(30));
        when(rs.getObject("warning_window_days")).thenReturn(30);
        when(rs.getString("training_status")).thenReturn("NOT_STARTED");
        when(rs.getString("compliance_status")).thenReturn("NON_COMPLIANT");
        when(rs.getBigDecimal("progress_percent")).thenReturn(BigDecimal.ZERO);
        when(rs.getObject("completion_date", LocalDate.class)).thenReturn(null);
        when(rs.getObject("completed_late")).thenReturn(null);
        when(rs.getObject("reference_date", LocalDate.class)).thenReturn(reference);
        when(rs.getTimestamp("calculated_at")).thenReturn(Timestamp.from(Instant.parse("2026-06-01T00:00:00Z")));
        return rs;
    }

    private static CurrentUser trainingUser() {
        return user(AppRole.TRAINING);
    }

    private static CurrentUser financeUser() {
        return user(AppRole.FINANCE);
    }

    private static CurrentUser user(AppRole role) {
        return new CurrentUser() {
            @Override
            public UUID id() {
                return UUID.randomUUID();
            }

            @Override
            public String email() {
                return "user@example.invalid";
            }

            @Override
            public AppRole role() {
                return role;
            }
        };
    }
}
