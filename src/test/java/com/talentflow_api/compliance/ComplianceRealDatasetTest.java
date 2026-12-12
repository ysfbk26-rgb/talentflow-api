package com.talentflow_api.compliance;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.compliance.service.ComplianceDtos.BusinessUnitKpiReportDto;
import com.talentflow_api.compliance.service.ComplianceDtos.KpiOverviewDto;
import com.talentflow_api.compliance.service.ComplianceDtos.LearningPathProgressDto;
import com.talentflow_api.compliance.service.ComplianceEngineService;
import com.talentflow_api.compliance.service.ComplianceEngineService.RecomputeResult;
import com.talentflow_api.compliance.service.ComplianceQueryService;
import com.talentflow_api.compliance.service.ComplianceQueryService.ObligationFilter;
import com.talentflow_api.compliance.service.KpiService;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.service.ImportOrchestrationService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** Imports every real hackathon dataset, then verifies compliance, learning path and KPI outputs end to end. */
@SpringBootTest
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "TALENTFLOW_DATASETS_DIR", matches = ".+")
class ComplianceRealDatasetTest {

    @Autowired
    private ImportOrchestrationService imports;

    @Autowired
    private ComplianceEngineService engine;

    @Autowired
    private ComplianceQueryService queries;

    @Autowired
    private KpiService kpis;

    @Autowired
    private BusinessParameterService parameters;

    @Autowired
    private JdbcTemplate jdbc;

    private static CurrentUser user(AppRole role, String email) {
        return new CurrentUser() {
            public UUID id() {
                return UUID.randomUUID();
            }

            public String email() {
                return email;
            }

            public AppRole role() {
                return role;
            }
        };
    }

    private void run(ImportSourceType type, String relative) throws Exception {
        Path file = Path.of(System.getenv("TALENTFLOW_DATASETS_DIR")).resolve(relative);
        System.out.println("IMPORT "
                + imports.importFile(
                        type, file.getFileName().toString(), Files.readAllBytes(file), null, "it@example.invalid"));
    }

    @Test
    void realDatasetsProduceDeterministicComplianceAndKpis() throws Exception {
        String ref = "01_Reference_Datasets/";
        String comp = "02_Complementary_Datasets/";
        run(ImportSourceType.HR_REGISTER, ref + "KLx360_Employee_ 18 Nov 2026 15_15.xlsx");
        run(ImportSourceType.CONTRACT_HISTORY, comp + "Employee_Contract_History.csv");
        run(ImportSourceType.CATALOGUE, comp + "Training_Catalogue.csv");
        run(ImportSourceType.PIFOR_MAPPING, comp + "PIFOR_Course_Mapping.csv");
        run(ImportSourceType.LEARNING_PATHS, comp + "Learning_Paths.csv");
        run(ImportSourceType.LEARNING_PATH_ASSIGNMENTS, comp + "Learning_Path_Assignments.csv");
        run(ImportSourceType.PLATFORM_ACCESS, comp + "Platform_Access.csv");
        run(ImportSourceType.ASSIGNMENTS, comp + "Training_Assignments.csv");
        run(ImportSourceType.CERTIFICATIONS, comp + "Certifications.csv");
        run(ImportSourceType.IFCAM_ACTIVITY, ref + "20261118_Extract_IFCAM - Copia.csv");
        run(ImportSourceType.LINKEDIN, ref + "LinkedIn_LearnerDetail_30Sep2026-31Oct2026.csv");
        run(ImportSourceType.PLURALSIGHT, ref + "Pluralsight_CourseSummary_202610.csv");
        run(ImportSourceType.SUPPLEMENTARY_ACTIVITY, comp + "Supplementary_Learning_Activity.csv");

        assertThat(count("training_assignments")).isEqualTo(300);
        assertThat(count("certifications")).isEqualTo(60);
        assertThat(jdbc.queryForObject(
                        "select count(*) from pifor_course_mappings where course_id is not null", Long.class))
                .isEqualTo(13);

        RecomputeResult first = engine.recompute("TRAINING");
        System.out.println("RECOMPUTE " + first);
        List<java.util.Map<String, Object>> ids1 = jdbc.queryForList("select id from obligations order by id");
        RecomputeResult second = engine.recompute("TRAINING");
        assertThat(second.obligations()).isEqualTo(first.obligations());
        assertThat(second.employeesByState()).isEqualTo(first.employeesByState());
        assertThat(jdbc.queryForList("select id from obligations order by id"))
                .as("stable ids")
                .isEqualTo(ids1);
        assertThat(first.activeEmployees()).isPositive();
        assertThat(first.obligationsBySource()).containsKeys("PIFOR", "MANDATORY_ASSIGNMENT", "CERTIFICATION");

        // Only validated, role-relevant certifications become obligations.
        assertThat(first.obligationsBySource().get("CERTIFICATION"))
                .isEqualTo(jdbc.queryForObject(
                                "select count(*) from certifications c join employee_compliance_statuses s on s.employee_id = c.employee_id"
                                        + " where c.validation_state = 'VALIDATED' and c.role_relevant",
                                Long.class)
                        .intValue());
        // Recommendations / voluntary never create obligations: every assignment-sourced obligation is a MANDATORY
        // course.
        assertThat(jdbc.queryForObject(
                        "select count(*) from obligations o where o.sources like '%MANDATORY_ASSIGNMENT%' and not exists"
                                + " (select 1 from training_assignments a where a.employee_id = o.employee_id"
                                + " and a.course_id = o.course_id and a.assignment_type = 'MANDATORY')",
                        Long.class))
                .isZero();

        KpiOverviewDto org = kpis.overview(user(AppRole.TRAINING, "pedro.almeida.luar.00030@example.invalid"), null);
        System.out.println("KPI ORG " + org);
        assertThat(org.activeHeadcount()).isEqualTo(first.activeEmployees());
        assertThat(org.employeesByState().values().stream()
                        .mapToLong(Long::longValue)
                        .sum())
                .isEqualTo(org.activeHeadcount());

        BusinessUnitKpiReportDto byBu = kpis.byBusinessUnit();
        long headcount = byBu.rows().stream().mapToLong(r -> r.headcount()).sum();
        long num = byBu.rows().stream()
                .mapToLong(r -> r.employeeComplianceRate().numerator())
                .sum();
        long den = byBu.rows().stream()
                .mapToLong(r -> r.employeeComplianceRate().denominator())
                .sum();
        assertThat(headcount).isEqualTo(org.activeHeadcount());
        assertThat(num).isEqualTo(org.employeeComplianceRate().numerator());
        assertThat(den).isEqualTo(org.employeeComplianceRate().denominator());
        byBu.rows()
                .forEach(r -> System.out.println("BU " + r.businessUnitName() + " hc=" + r.headcount() + " rate="
                        + r.employeeComplianceRate().value() + " nc=" + r.nonCompliantEmployees()));

        KpiOverviewDto manager = kpis.overview(user(AppRole.MANAGER, "adriana.ramos.01875@example.invalid"), null);
        KpiOverviewDto employee = kpis.overview(user(AppRole.EMPLOYEE, "adriana.esteves.00279@example.invalid"), null);
        System.out.println("KPI MANAGER " + manager);
        System.out.println("KPI EMPLOYEE " + employee);
        assertThat(employee.activeHeadcount()).isLessThanOrEqualTo(1);
        assertThat(manager.activeHeadcount()).isLessThan(org.activeHeadcount());

        var page = queries.obligations(
                user(AppRole.EMPLOYEE, "adriana.esteves.00279@example.invalid"),
                new ObligationFilter(null, null, null, null, null),
                0,
                50);
        assertThat(page.content())
                .allMatch(o -> o.employee().email().equalsIgnoreCase("adriana.esteves.00279@example.invalid")
                        || o.employee()
                                .id()
                                .equals(page.content().getFirst().employee().id()));

        List<LearningPathProgressDto> paths =
                queries.learningPathProgress(user(AppRole.TRAINING, "pedro.almeida.luar.00030@example.invalid"), null);
        assertThat(paths).hasSize(30);
        paths.forEach(p -> System.out.println("PATH " + p.assignmentCode() + " "
                + p.employee().email() + " " + p.mandatoryCompleted() + "/" + p.mandatoryTotal() + " " + p.status()));
        assertThat(paths).allMatch(p -> p.mandatoryCompleted() <= p.mandatoryTotal());

        assertThat(queries.piforRules()).hasSize(9);

        // Parameter change triggers a different evaluation; reset restores the baseline exactly.
        parameters.update(BusinessParameterService.REFERENCE_DATE, "2027-06-30", "TRAINING");
        engine.ensureCurrent();
        KpiOverviewDto later = kpis.overview(user(AppRole.TRAINING, "pedro.almeida.luar.00030@example.invalid"), null);
        System.out.println("KPI LATER " + later.employeesByState());
        parameters.reset(BusinessParameterService.REFERENCE_DATE, "TRAINING");
        engine.ensureCurrent();
        KpiOverviewDto restored =
                kpis.overview(user(AppRole.TRAINING, "pedro.almeida.luar.00030@example.invalid"), null);
        assertThat(restored.employeesByState()).isEqualTo(org.employeesByState());
        assertThat(jdbc.queryForObject(
                        "select count(*) from audit_events where event_type in ('BUSINESS_PARAMETER_UPDATED','BUSINESS_PARAMETER_RESET')",
                        Long.class))
                .isGreaterThanOrEqualTo(2);
    }

    private long count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Long.class);
    }
}
