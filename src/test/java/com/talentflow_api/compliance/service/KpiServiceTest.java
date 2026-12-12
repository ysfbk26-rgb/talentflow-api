package com.talentflow_api.compliance.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.compliance.service.ComplianceDtos.EmployeeRef;
import com.talentflow_api.compliance.service.ComplianceDtos.KpiOverviewDto;
import com.talentflow_api.compliance.service.ComplianceDtos.LearningPathProgressDto;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeScope;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.RowMapper;

class KpiServiceTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final EmployeeAccessPolicy accessPolicy = mock(EmployeeAccessPolicy.class);
    private final ComplianceEngineService engine = mock(ComplianceEngineService.class);
    private final ComplianceQueryService queries = mock(ComplianceQueryService.class);
    private final BusinessParameterService parameters = mock(BusinessParameterService.class);
    private final KpiService service = new KpiService(jdbc, accessPolicy, engine, queries, parameters);

    private final UUID employeeId = UUID.randomUUID();
    private final UUID managerId = UUID.randomUUID();
    private final UUID buId = UUID.randomUUID();
    private final LocalDate reference = LocalDate.of(2026, 6, 1);

    @BeforeEach
    void reportingWindow() {
        when(parameters.referenceDate()).thenReturn(reference);
        when(parameters.date(BusinessParameterService.REPORTING_START)).thenReturn(reference.minusMonths(1));
        when(parameters.date(BusinessParameterService.REPORTING_END)).thenReturn(reference);
        stubPeopleAndFacts();
    }

    @Test
    void overviewRespectsOrganizationScope() {
        when(accessPolicy.scopeFor(any())).thenReturn(new EmployeeScope.All());

        KpiOverviewDto overview = service.overview(trainingUser(), null);

        assertThat(overview.scope()).isEqualTo("ORGANIZATION");
        assertThat(overview.activeHeadcount()).isEqualTo(1);
        assertThat(overview.observedHours()).isEqualByComparingTo("0");
        verify(engine).ensureCurrent();
    }

    @Test
    void overviewNarrowsToSelfScope() {
        when(accessPolicy.scopeFor(any())).thenReturn(new EmployeeScope.Self(employeeId));
        when(queries.learningPathProgress(eq(new EmployeeScope.Self(employeeId)), eq(null)))
                .thenReturn(List.of(pathProgress(employeeId)));

        KpiOverviewDto overview = service.overview(employeeUser(), buId);

        assertThat(overview.scope()).isEqualTo("SELF");
        assertThat(overview.activeHeadcount()).isEqualTo(1);
        assertThat(overview.learningPathAssignments()).isEqualTo(1);
    }

    private void stubPeopleAndFacts() {
        when(jdbc.query(anyString(), any(RowMapper.class))).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(personRow(), 0));
        });
        when(jdbc.query(
                        eq("select employee_id, kind, compliance_status from obligations"),
                        any(ResultSetExtractor.class)))
                .thenAnswer(invocation -> {
                    ResultSetExtractor<?> extractor = invocation.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.next()).thenReturn(true, false);
                    when(rs.getObject(1, UUID.class)).thenReturn(employeeId);
                    when(rs.getString(2)).thenReturn("TRAINING");
                    when(rs.getString(3)).thenReturn("COMPLIANT");
                    return extractor.extractData(rs);
                });
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(), any()))
                .thenAnswer(invocation -> {
                    ResultSetExtractor<?> extractor = invocation.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.next()).thenReturn(true, false);
                    when(rs.getObject(1, UUID.class)).thenReturn(employeeId);
                    when(rs.getString(2)).thenReturn("COURSERA");
                    when(rs.getString(3)).thenReturn("c1");
                    when(rs.getObject(4, UUID.class)).thenReturn(UUID.randomUUID());
                    when(rs.getBigDecimal(5)).thenReturn(new BigDecimal("4"));
                    when(rs.getBoolean(6)).thenReturn(true);
                    when(rs.getBigDecimal(7)).thenReturn(new BigDecimal("100"));
                    return extractor.extractData(rs);
                });
        when(queries.learningPathProgress(any(EmployeeScope.class), eq(null))).thenReturn(List.of());
    }

    private ResultSet personRow() throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject(1, UUID.class)).thenReturn(employeeId);
        when(rs.getObject(2, UUID.class)).thenReturn(managerId);
        when(rs.getObject(3, UUID.class)).thenReturn(buId);
        when(rs.getString(4)).thenReturn("Engineering");
        when(rs.getBoolean(5)).thenReturn(true);
        when(rs.getString(6)).thenReturn("COMPLIANT");
        return rs;
    }

    private LearningPathProgressDto pathProgress(UUID id) {
        return new LearningPathProgressDto(
                UUID.randomUUID(),
                "A1",
                new EmployeeRef(id, "Ada", "ada@example.invalid", buId, "Engineering"),
                UUID.randomUUID(),
                "LP1",
                "Path",
                reference,
                reference.plusMonths(1),
                2,
                1,
                new BigDecimal("50"),
                "IN_PROGRESS",
                false,
                null,
                List.of());
    }

    private static CurrentUser trainingUser() {
        return user(AppRole.TRAINING);
    }

    private static CurrentUser employeeUser() {
        return user(AppRole.EMPLOYEE);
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
