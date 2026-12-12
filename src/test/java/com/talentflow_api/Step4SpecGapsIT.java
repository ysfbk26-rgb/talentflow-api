package com.talentflow_api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.talentflow_api.assignments.service.AssignmentDtos.AssignmentDto;
import com.talentflow_api.assignments.service.AssignmentDtos.AssignmentFilter;
import com.talentflow_api.assignments.service.AssignmentDtos.BulkAssignRequest;
import com.talentflow_api.assignments.service.AssignmentDtos.BulkAssignResult;
import com.talentflow_api.assignments.service.AssignmentDtos.CreateAssignmentRequest;
import com.talentflow_api.assignments.service.AssignmentService;
import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.catalogue.domain.ProviderCode;
import com.talentflow_api.catalogue.service.CatalogueAdminService;
import com.talentflow_api.catalogue.service.CatalogueAdminService.CreateCourseRequest;
import com.talentflow_api.catalogue.service.CatalogueAdminService.UpdateCourseRequest;
import com.talentflow_api.catalogue.service.CatalogueDtos.CourseDto;
import com.talentflow_api.catalogue.service.CourseImpactService;
import com.talentflow_api.catalogue.service.CourseImpactService.CourseImpactDto;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.compliance.service.ComplianceEngineService;
import com.talentflow_api.compliance.service.ComplianceQueryService;
import com.talentflow_api.compliance.service.ComplianceQueryService.ObligationFilter;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.service.ImportOrchestrationService;
import com.talentflow_api.notifications.service.ReminderService;
import com.talentflow_api.notifications.service.ReminderService.ReminderDto;
import com.talentflow_api.notifications.service.ReminderService.ReminderRequest;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** Step 4 spec gaps on PostgreSQL with the real datasets: AT01/AT06, AT07, AT10 and AT14. */
@SpringBootTest
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "TALENTFLOW_DATASETS_DIR", matches = ".+")
class Step4SpecGapsIT {

    @Autowired
    private ImportOrchestrationService imports;

    @Autowired
    private AssignmentService assignments;

    @Autowired
    private CatalogueAdminService catalogue;

    @Autowired
    private CourseImpactService courseImpact;

    @Autowired
    private ReminderService reminders;

    @Autowired
    private ComplianceEngineService engine;

    @Autowired
    private ComplianceQueryService compliance;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private EmployeeIdentityResolver identities;

    @Autowired
    private JdbcTemplate jdbc;

    private CurrentUser user(AppRole role, String email) {
        AppUser appUser = users.findByEmailIgnoreCase(email).orElseGet(() -> {
            AppUser created = new AppUser();
            created.setEmail(email);
            created.setPasswordHash("{noop}test-only");
            return users.save(created);
        });
        UUID id = appUser.getId();
        return new CurrentUser() {
            public UUID id() {
                return id;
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
        imports.importFile(type, file.getFileName().toString(), Files.readAllBytes(file), null, "it@example.invalid");
    }

    private long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private static HttpStatus status(Runnable action) {
        DomainException e = catchThrowableOfType(DomainException.class, action::run);
        assertThat(e).as("expected a DomainException").isNotNull();
        return e.getStatus();
    }

    private long mandatoryObligations(UUID employeeId) {
        return count(
                "select count(*) from obligations where employee_id = ? and sources like '%MANDATORY_ASSIGNMENT%'",
                employeeId);
    }

    /** Removes every row this test creates so the exact-count dataset tests sharing the database stay green. */
    private void cleanup() {
        String courses = "select id from courses where course_code ~ '^S4[FGP]-'";
        jdbc.update("delete from obligations where course_id in (" + courses + ")");
        jdbc.update("delete from training_requests where course_id in (" + courses + ")");
        jdbc.update("delete from training_assignments where course_id in (" + courses + ")");
        jdbc.update("delete from courses where course_code ~ '^S4[FGP]-'");
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        cleanup();
        engine.recompute(null);
    }

    @Test
    void assignmentsRemindersCatalogueAndScopedExport() throws Exception {
        cleanup();
        String ref = "01_Reference_Datasets/";
        String comp = "02_Complementary_Datasets/";
        run(ImportSourceType.HR_REGISTER, ref + "KLx360_Employee_ 18 Nov 2026 15_15.xlsx");
        run(ImportSourceType.CONTRACT_HISTORY, comp + "Employee_Contract_History.csv");
        run(ImportSourceType.CATALOGUE, comp + "Training_Catalogue.csv");
        run(ImportSourceType.ASSIGNMENTS, comp + "Training_Assignments.csv");
        engine.recompute(null);

        Map<String, Object> pair = jdbc.queryForList("""
                        select r.id as report_id, coalesce(r.email_klx, r.email) as report,
                               m.id as manager_id, coalesce(m.email_klx, m.email) as manager
                        from employees r join employees m on m.id = r.manager_id
                        where r.active and m.active and coalesce(r.email_klx, r.email) is not null
                          and coalesce(m.email_klx, m.email) is not null
                          and coalesce(m.email_klx, m.email) not like 'pedro.almeida.luar%'
                          and coalesce(r.email_klx, r.email) not like 'pedro.almeida.luar%'
                        order by r.full_name limit 50
                        """).stream()
                .filter(p -> identities.findUnique((String) p.get("report")).isPresent()
                        && identities.findUnique((String) p.get("manager")).isPresent())
                .findFirst()
                .orElseThrow();
        UUID reportId = (UUID) pair.get("report_id");
        UUID managerId = (UUID) pair.get("manager_id");
        UUID outsiderId = jdbc.queryForObject(
                "select id from employees where active and id <> ? and (manager_id is null or manager_id <> ?)"
                        + " order by full_name limit 1",
                UUID.class,
                managerId,
                managerId);
        CurrentUser training = user(AppRole.TRAINING, "pedro.almeida.luar.00030@example.invalid");
        CurrentUser manager = user(AppRole.MANAGER, (String) pair.get("manager"));
        CurrentUser employee = user(AppRole.EMPLOYEE, (String) pair.get("report"));
        CurrentUser finance = user(AppRole.FINANCE, "pedro.almeida.luar.00030@example.invalid");
        String suffix = Long.toHexString(System.nanoTime()).toUpperCase();
        LocalDate due = LocalDate.now().plusDays(45);

        // AT10: create / edit (Training only), audited with before/after.
        CourseDto free = catalogue.create(
                training,
                new CreateCourseRequest(
                        "S4F-" + suffix,
                        "Step4 Free Course",
                        "Free",
                        "Compliance",
                        ProviderCode.IFCAM,
                        null,
                        new BigDecimal("2"),
                        false,
                        null,
                        "https://example.invalid/free"));
        CourseDto free2 = catalogue.create(
                training,
                new CreateCourseRequest(
                        "S4G-" + suffix,
                        "Step4 Free Course 2",
                        null,
                        "Soft Skills",
                        ProviderCode.LINKEDIN,
                        null,
                        new BigDecimal("1.5"),
                        false,
                        null,
                        "https://example.invalid/course"));
        CourseDto paid = catalogue.create(
                training,
                new CreateCourseRequest(
                        "S4P-" + suffix,
                        "Step4 Paid Course",
                        null,
                        "Technical",
                        ProviderCode.PLURALSIGHT,
                        null,
                        new BigDecimal("8"),
                        true,
                        new BigDecimal("250"),
                        "https://example.invalid/paid"));
        assertThat(free.active()).isTrue();
        assertThat(free.paid()).isFalse();
        assertThat(paid.paid()).isTrue();
        CourseDto edited = catalogue.update(
                training,
                free.id(),
                new UpdateCourseRequest(
                        "Step4 Free Course (edited)",
                        "Edited",
                        "Compliance",
                        new BigDecimal("3"),
                        false,
                        null,
                        "https://example.invalid/free-v2"));
        assertThat(edited.title()).isEqualTo("Step4 Free Course (edited)");
        assertThat(status(() -> catalogue.update(
                        manager,
                        free.id(),
                        new UpdateCourseRequest("x", null, "c", null, false, null, "https://example.invalid/x"))))
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(count(
                        "select count(*) from audit_events where entity_id = ? and event_type = 'COURSE_UPDATED'"
                                + " and before_state is not null and after_state is not null",
                        free.id().toString()))
                .isEqualTo(1);

        // AT01: bulk mandatory assignment (Training), duplicates skipped, notifications, compliance recomputed.
        long reportMandatoryBefore = mandatoryObligations(reportId);
        BulkAssignResult bulk = assignments.bulkAssign(
                training, new BulkAssignRequest(free.id(), List.of(reportId, outsiderId), due, "Annual refresh"));
        assertThat(bulk.created()).isEqualTo(2);
        BulkAssignResult again = assignments.bulkAssign(
                training, new BulkAssignRequest(free.id(), List.of(reportId, outsiderId), due, null));
        assertThat(again.created()).isZero();
        assertThat(again.skippedDuplicates()).isEqualTo(2);
        assertThat(status(() -> assignments.bulkAssign(
                        manager, new BulkAssignRequest(free.id(), List.of(reportId), due, null))))
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(count(
                        "select count(*) from notifications where recipient_employee_id = ?"
                                + " and notification_type = 'MANDATORY_ASSIGNMENT'",
                        reportId))
                .isGreaterThanOrEqualTo(1);
        assertThat(count(
                        "select count(*) from obligations where employee_id = ? and course_id = ?"
                                + " and sources like '%MANDATORY_ASSIGNMENT%'",
                        reportId, free.id()))
                .as("compliance recomputed after commit")
                .isEqualTo(1);
        assertThat(mandatoryObligations(reportId)).isEqualTo(reportMandatoryBefore + 1);

        // AT01: manager recommends / assigns to direct reports only.
        AssignmentDto rec1 = assignments.create(
                manager, new CreateAssignmentRequest(reportId, free2.id(), "RECOMMENDED", null, "Good fit"));
        AssignmentDto rec2 = assignments.create(
                manager, new CreateAssignmentRequest(reportId, paid.id(), "RECOMMENDATION", null, null));
        assertThat(rec1.status()).isEqualTo("PENDING");
        assertThat(rec1.countsForCompliance()).isFalse();
        assertThat(status(() -> assignments.create(
                        manager, new CreateAssignmentRequest(outsiderId, free2.id(), "RECOMMENDED", null, null))))
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(status(() -> assignments.create(
                        manager, new CreateAssignmentRequest(reportId, free2.id(), "MANDATORY", null, null))))
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(status(() -> assignments.create(
                        employee, new CreateAssignmentRequest(reportId, free2.id(), "RECOMMENDED", null, null))))
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(count(
                        "select count(*) from notifications where recipient_employee_id = ?"
                                + " and notification_type = 'RECOMMENDATION'",
                        reportId))
                .isGreaterThanOrEqualTo(2);

        // AT01/AT06: employee accepts one, then all; denominator unchanged by recommendations and voluntary.
        long obligationsBefore = count("select count(*) from obligations where employee_id = ?", reportId);
        assertThat(assignments.accept(employee, rec1.id()).status()).isEqualTo("ACCEPTED");
        assertThat(assignments.acceptAll(employee).accepted()).isGreaterThanOrEqualTo(1);
        assertThat(assignments.get(rec2.id()).status()).isEqualTo("ACCEPTED");
        assertThat(status(() -> assignments.accept(manager, rec1.id()))).isIn(HttpStatus.NOT_FOUND);
        AssignmentDto enrolled = assignments.selfEnrol(employee, free2.id());
        assertThat(enrolled.assignmentType()).isEqualTo("VOLUNTARY");
        assertThat(status(() -> assignments.selfEnrol(employee, free2.id()))).isEqualTo(HttpStatus.CONFLICT);
        assertThat(status(() -> assignments.selfEnrol(employee, paid.id()))).isEqualTo(HttpStatus.CONFLICT);
        engine.recompute(null);
        assertThat(count("select count(*) from obligations where employee_id = ?", reportId))
                .as("recommendations and voluntary enrolments never enter the compliance denominator")
                .isEqualTo(obligationsBefore);
        assertThat(count("select count(*) from audit_events where event_type in"
                        + " ('RECOMMENDATION_ACCEPTED', 'SELF_ENROLLED', 'ASSIGNMENT_CREATED',"
                        + " 'ASSIGNMENT_BULK_CREATED') and occurred_at > now() - interval '1 hour'"))
                .isGreaterThanOrEqualTo(5);
        assertThat(assignments
                        .list(employee, new AssignmentFilter(null, null, null, null, null), 0, 500)
                        .content())
                .allMatch(a -> a.employee().id().equals(reportId));
        assertThat(status(() -> assignments.list(finance, new AssignmentFilter(null, null, null, null, null), 0, 10)))
                .isEqualTo(HttpStatus.FORBIDDEN);

        // AT10: deactivation blocks new enrolment / assignment, keeps existing obligations and target dates.
        LocalDate targetBefore = jdbc.queryForObject(
                "select target_date from obligations where employee_id = ? and course_id = ?",
                LocalDate.class,
                reportId,
                free.id());
        // The "Retire course" dialog shows what stays in flight; the figures match the tables.
        CourseImpactDto impact = courseImpact.impact(free.id());
        assertThat(impact.assignedEmployees())
                .isEqualTo(count(
                        "select count(distinct employee_id) from training_assignments where course_id = ?", free.id()))
                .isGreaterThanOrEqualTo(1);
        assertThat(impact.openObligations())
                .isEqualTo(count(
                        "select count(*) from obligations where course_id = ?"
                                + " and (training_status is null or training_status <> 'COMPLETED')",
                        free.id()));
        assertThat(impact.pendingRequests())
                .isEqualTo(count(
                        "select count(*) from training_requests where course_id = ? and state = 'PENDING'", free.id()));
        assertThat(impact.learningPaths())
                .isEqualTo(count(
                        "select count(distinct learning_path_id) from learning_path_modules where course_id = ?",
                        free.id()));
        assertThat(catalogue.setActive(training, free.id(), false).active()).isFalse();
        assertThat(courseImpact.impact(free.id()))
                .as("deactivation keeps everything the dialog promised to keep")
                .isEqualTo(impact);
        UUID third = jdbc.queryForObject(
                "select id from employees where active and id not in (?, ?) order by full_name limit 1",
                UUID.class,
                reportId,
                outsiderId);
        assertThat(status(() ->
                        assignments.bulkAssign(training, new BulkAssignRequest(free.id(), List.of(third), due, null))))
                .isEqualTo(HttpStatus.CONFLICT);
        assertThat(status(() -> assignments.create(
                        manager, new CreateAssignmentRequest(reportId, free.id(), "RECOMMENDED", null, null))))
                .isEqualTo(HttpStatus.CONFLICT);
        assertThat(status(() -> assignments.selfEnrol(employee, free.id()))).isEqualTo(HttpStatus.CONFLICT);
        engine.recompute(null);
        assertThat(jdbc.queryForObject(
                        "select target_date from obligations where employee_id = ? and course_id = ?",
                        LocalDate.class,
                        reportId,
                        free.id()))
                .isEqualTo(targetBefore);
        assertThat(count(
                        "select count(*) from audit_events where entity_id = ? and event_type = 'COURSE_DEACTIVATED'",
                        free.id().toString()))
                .isEqualTo(1);
        assertThat(catalogue.setActive(training, free.id(), true).active()).isTrue();

        // AT07: manager reminds a direct report (visible + audited), never a non-report.
        ReminderDto reminder = reminders.remind(manager, reportId, new ReminderRequest(null));
        assertThat(reminder.message()).isNotBlank();
        assertThat(count(
                        "select count(*) from notifications where id = ? and recipient_employee_id = ?"
                                + " and notification_type = 'REMINDER'",
                        reminder.notificationId(),
                        reportId))
                .isEqualTo(1);
        assertThat(count(
                        "select count(*) from audit_events where event_type = 'REMINDER_SENT' and entity_id = ?",
                        reportId.toString()))
                .isGreaterThanOrEqualTo(1);
        assertThat(status(() -> reminders.remind(manager, outsiderId, new ReminderRequest("hi"))))
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(status(() -> reminders.remind(employee, reportId, null))).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(reminders
                        .remind(training, outsiderId, new ReminderRequest("Custom"))
                        .message())
                .isEqualTo("Custom");

        // AT14: role-scoped CSV export.
        ObligationFilter all = new ObligationFilter(null, null, null, null, null);
        List<String> employeeCsv = lines(compliance.obligationsCsv(employee, all));
        assertThat(employeeCsv.getFirst()).startsWith("Employee ID,Employee Name,Work Email");
        assertThat(employeeCsv.getFirst()).doesNotContain("Birth").doesNotContain("Nationality");
        assertThat(employeeCsv.stream().skip(1).map(l -> l.split(",")[0]).collect(Collectors.toSet()))
                .containsOnly(reportId.toString());
        assertThat(employeeCsv)
                .hasSize(1 + (int) count("select count(*) from obligations where employee_id = ?", reportId));
        Set<String> team = jdbc
                .queryForList(
                        "select id::text from employees where id = ? or manager_id = ?",
                        String.class,
                        managerId,
                        managerId)
                .stream()
                .collect(Collectors.toSet());
        List<String> managerCsv = lines(compliance.obligationsCsv(manager, all));
        assertThat(managerCsv.stream().skip(1).map(l -> l.split(",")[0]).collect(Collectors.toSet()))
                .isSubsetOf(team)
                .contains(reportId.toString());
        List<String> trainingCsv = lines(compliance.obligationsCsv(training, all));
        assertThat(trainingCsv).hasSize(1 + (int) count("select count(*) from obligations"));
        List<String> nonCompliant = lines(
                compliance.obligationsCsv(training, new ObligationFilter("NON_COMPLIANT", null, null, null, null)));
        assertThat(nonCompliant)
                .hasSize(1 + (int) count("select count(*) from obligations where compliance_status = 'NON_COMPLIANT'"));
        assertThat(status(() -> compliance.obligationsCsv(finance, all))).isEqualTo(HttpStatus.FORBIDDEN);
        System.out.println("STEP4 CSV rows employee=" + (employeeCsv.size() - 1) + " manager=" + (managerCsv.size() - 1)
                + " training=" + (trainingCsv.size() - 1));
    }

    private static List<String> lines(byte[] csv) {
        String text = new String(csv, StandardCharsets.UTF_8).replace("\uFEFF", "");
        return Arrays.stream(text.split("\r\n")).filter(l -> !l.isEmpty()).toList();
    }
}
