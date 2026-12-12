package com.talentflow_api.requests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.certifications.service.CertificationDtos.CertificationDto;
import com.talentflow_api.certifications.service.CertificationDtos.RejectCertification;
import com.talentflow_api.certifications.service.CertificationDtos.SubmitCertification;
import com.talentflow_api.certifications.service.CertificationService;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.compliance.service.ComplianceEngineService;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.service.ImportBatchSummary;
import com.talentflow_api.imports.service.ImportOrchestrationService;
import com.talentflow_api.notifications.service.NotificationService;
import com.talentflow_api.notifications.service.NotificationService.NewNotification;
import com.talentflow_api.requests.domain.ApprovalDecision;
import com.talentflow_api.requests.domain.NotificationType;
import com.talentflow_api.requests.service.ApproverConfigService;
import com.talentflow_api.requests.service.RequestDtos.ApproverUpdate;
import com.talentflow_api.requests.service.RequestDtos.DecisionRequest;
import com.talentflow_api.requests.service.RequestDtos.RequestDto;
import com.talentflow_api.requests.service.RequestDtos.RequestFilter;
import com.talentflow_api.requests.service.RequestDtos.SubmitRequest;
import com.talentflow_api.requests.service.TrainingRequestService;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** Step 3B end to end on PostgreSQL: idempotent request/approval import, live workflow, certifications, notifications. */
@SpringBootTest
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "TALENTFLOW_DATASETS_DIR", matches = ".+")
class RequestsCertificationsRealDatasetTest {

    @Autowired
    private ImportOrchestrationService imports;

    @Autowired
    private TrainingRequestService requests;

    @Autowired
    private ApproverConfigService approverConfig;

    @Autowired
    private CertificationService certifications;

    @Autowired
    private NotificationService notifications;

    @Autowired
    private ComplianceEngineService engine;

    @Autowired
    private BusinessParameterService parameters;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private com.talentflow_api.organization.service.EmployeeIdentityResolver identities;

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

    private ImportBatchSummary run(ImportSourceType type, String relative) throws Exception {
        Path file = Path.of(System.getenv("TALENTFLOW_DATASETS_DIR")).resolve(relative);
        ImportBatchSummary s = imports.importFile(
                type, file.getFileName().toString(), Files.readAllBytes(file), null, "it@example.invalid");
        System.out.println("IMPORT " + s);
        return s;
    }

    private long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    @Test
    void requestsApprovalsCertificationsAndNotifications() throws Exception {
        String ref = "01_Reference_Datasets/";
        String comp = "02_Complementary_Datasets/";
        run(ImportSourceType.HR_REGISTER, ref + "KLx360_Employee_ 18 Nov 2026 15_15.xlsx");
        run(ImportSourceType.CONTRACT_HISTORY, comp + "Employee_Contract_History.csv");
        run(ImportSourceType.CATALOGUE, comp + "Training_Catalogue.csv");
        run(ImportSourceType.ASSIGNMENTS, comp + "Training_Assignments.csv");
        run(ImportSourceType.CERTIFICATIONS, comp + "Certifications.csv");
        long notificationsBefore = count("select count(*) from notifications");
        ImportBatchSummary req1 = run(ImportSourceType.REQUESTS, comp + "Training_Requests.csv");
        ImportBatchSummary ap1 = run(ImportSourceType.APPROVALS, comp + "Training_Approvals.csv");
        ImportBatchSummary req2 = run(ImportSourceType.REQUESTS, comp + "Training_Requests.csv");
        ImportBatchSummary ap2 = run(ImportSourceType.APPROVALS, comp + "Training_Approvals.csv");
        assertThat(
                        count(
                                "select count(*) from training_requests where provenance is distinct from 'Application submission'"))
                .isEqualTo(100);
        assertThat(count("select count(*) from training_approvals where approver_user_id is null"))
                .isEqualTo(160);
        assertThat(req2.importedCount()).isZero();
        assertThat(ap2.importedCount()).isZero();
        assertThat(count("select count(*) from notifications"))
                .as("no notification on import")
                .isEqualTo(notificationsBefore);
        Map<String, Object> states = jdbc.queryForMap("select count(*) filter (where state='APPROVED') a,"
                + " count(*) filter (where state='PENDING') p, count(*) filter (where state='REJECTED') r"
                + " from training_requests where provenance is distinct from 'Application submission'");
        System.out.println("REQUEST STATES " + states + " first=" + req1.importedCount() + "/" + ap1.importedCount());
        assertThat(states).containsEntry("a", 40L).containsEntry("p", 40L).containsEntry("r", 20L);

        // Seeded history derives the same state; seeded decisions carry no person.
        CurrentUser training = user(AppRole.TRAINING, "pedro.almeida.luar.00030@example.invalid");
        assertThat(requests.list(training, new RequestFilter(null, null, null, null, null), 0, 200)
                        .totalElements())
                .isGreaterThanOrEqualTo(100);
        RequestDto r2 = requests.list(training, new RequestFilter(null, null, null, null, "R002"), 0, 5)
                .content()
                .getFirst();
        RequestDto r2d = requests.get(training, r2.id());
        assertThat(r2d.decisions()).hasSize(3).allMatch(d -> d.seeded());
        assertThat(r2d.requiredStages()).containsExactly("MANAGER", "TRAINING", "FINANCE");

        // Pick a manager / direct report pair, neither of them the Training user.
        // Uniqueness is checked in Java with the production identity resolver (no correlated scans).
        Map<String, Object> pair = jdbc.queryForList("""
                        select coalesce(r.email_klx, r.email) as report, coalesce(m.email_klx, m.email) as manager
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
        CurrentUser employee = user(AppRole.EMPLOYEE, (String) pair.get("report"));
        CurrentUser manager = user(AppRole.MANAGER, (String) pair.get("manager"));
        CurrentUser finance = user(AppRole.FINANCE, "pedro.almeida.luar.00030@example.invalid");
        approverConfig.update(AppRole.TRAINING, new ApproverUpdate(null, null, training.email()), "TRAINING");
        approverConfig.update(AppRole.FINANCE, new ApproverUpdate(null, null, finance.email()), "TRAINING");
        assertThat(count("select count(*) from audit_events where event_type = 'APPROVER_CONFIG_UPDATED'"))
                .isGreaterThanOrEqualTo(2);
        UUID courseId =
                jdbc.queryForObject("select id from courses where active order by course_code limit 1", UUID.class);

        // Paid request: Manager -> Training -> Finance, Finance cannot act early.
        RequestDto paid = requests.submit(
                employee,
                new SubmitRequest(null, courseId, null, new BigDecimal("150"), null, "CC-42", "Needed for project"));
        assertThat(paid.state()).isEqualTo("PENDING");
        assertThat(paid.currentStage()).isEqualTo("MANAGER");
        assertThat(count(
                        "select count(*) from notifications where related_entity_id = ? and notification_type = 'APPROVAL_PENDING'",
                        paid.id().toString()))
                .isEqualTo(1);
        assertThatThrownBy(
                        () -> requests.decide(finance, paid.id(), new DecisionRequest(ApprovalDecision.APPROVED, null)))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() ->
                        requests.decide(employee, paid.id(), new DecisionRequest(ApprovalDecision.APPROVED, null)))
                .isInstanceOf(DomainException.class);
        assertThat(requests.list(manager, new RequestFilter(null, true, null, null, null), 0, 50)
                        .content())
                .anyMatch(r -> r.id().equals(paid.id()) && r.canDecide());
        RequestDto afterManager =
                requests.decide(manager, paid.id(), new DecisionRequest(ApprovalDecision.APPROVED, "ok"));
        assertThat(afterManager.currentStage()).isEqualTo("TRAINING");
        RequestDto afterTraining =
                requests.decide(training, paid.id(), new DecisionRequest(ApprovalDecision.APPROVED, null));
        assertThat(afterTraining.currentStage()).isEqualTo("FINANCE");
        RequestDto done = requests.decide(finance, paid.id(), new DecisionRequest(ApprovalDecision.APPROVED, null));
        assertThat(done.state()).isEqualTo("APPROVED");
        assertThat(done.decisions()).hasSize(3).noneMatch(d -> d.seeded()).allMatch(d -> d.approverEmail() != null);
        assertThat(count("select count(*) from notifications where event_key = ?", "REQ:" + paid.id() + ":APPROVED"))
                .isEqualTo(1);

        // Free request rejected by the manager: ends immediately, Training can no longer act.
        RequestDto free = requests.submit(
                employee,
                new SubmitRequest(
                        null, null, "Internal workshop", BigDecimal.ZERO, new BigDecimal("4"), null, "Team skill"));
        assertThat(free.requiredStages()).containsExactly("MANAGER", "TRAINING");
        RequestDto rejected =
                requests.decide(manager, free.id(), new DecisionRequest(ApprovalDecision.REJECTED, "Not now"));
        assertThat(rejected.state()).isEqualTo("REJECTED");
        assertThatThrownBy(() ->
                        requests.decide(training, free.id(), new DecisionRequest(ApprovalDecision.APPROVED, null)))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("REJECTED");
        assertThat(count(
                        "select count(*) from audit_events where entity_type = 'TrainingRequest' and entity_id in (?, ?)",
                        paid.id().toString(),
                        free.id().toString()))
                .isEqualTo(6);

        // Notification dedup by eventKey.
        UUID recipient = paid.employee().id();
        NewNotification n =
                new NewNotification(recipient, null, NotificationType.REMINDER, "Dup", null, null, null, "TEST:dup");
        assertThat(notifications.notify(n)).isTrue();
        assertThat(notifications.notify(n)).isFalse();
        assertThat(count("select count(*) from notifications where event_key = 'TEST:dup'"))
                .isEqualTo(1);
        assertThat(notifications.unreadCount(employee).unreadCount()).isGreaterThanOrEqualTo(3);
        notifications.markAllRead(employee);
        assertThat(notifications.unreadCount(employee).unreadCount()).isZero();

        // Certification registration, validation recalculates compliance, rejection notifies.
        parameters.update(
                BusinessParameterService.REFERENCE_DATE,
                LocalDate.now().plusDays(30).toString(),
                "TRAINING");
        try {
            CertificationDto cert = certifications.submit(
                    employee,
                    new SubmitCertification(
                            null,
                            "Cloud Architect",
                            "Example Institute",
                            LocalDate.now().minusDays(5),
                            LocalDate.now().plusYears(2),
                            true,
                            "evidence://test/cloud",
                            BigDecimal.ZERO,
                            null,
                            null));
            assertThat(cert.validationState()).isEqualTo("PENDING");
            assertThat(count("select count(*) from obligations where certification_id = ?", cert.id()))
                    .isZero();
            assertThatThrownBy(() -> certifications.validate(manager, cert.id()))
                    .isInstanceOf(DomainException.class);
            CertificationDto validated = certifications.validate(training, cert.id());
            assertThat(validated.validationState()).isEqualTo("VALIDATED");
            assertThat(count("select count(*) from obligations where certification_id = ?", cert.id()))
                    .as("validation triggered compliance recalculation")
                    .isEqualTo(1);
            CertificationDto renewal = certifications.submit(
                    employee,
                    new SubmitCertification(
                            null,
                            "Cloud Architect",
                            "Example Institute",
                            LocalDate.now(),
                            LocalDate.now().plusYears(3),
                            true,
                            "evidence://test/cloud-2",
                            new BigDecimal("200"),
                            cert.id(),
                            "Renewal fee"));
            assertThat(renewal.replaces().id()).isEqualTo(cert.id());
            assertThat(renewal.linkedRequestId())
                    .as("paid certification follows the approval workflow")
                    .isNotNull();
            CertificationDto rejectedCert =
                    certifications.reject(training, renewal.id(), new RejectCertification("Evidence unreadable"));
            assertThat(rejectedCert.validationState()).isEqualTo("REJECTED");
            assertThat(count(
                            "select count(*) from notifications where event_key like 'CERT:%' and related_entity_id in (?, ?)",
                            cert.id().toString(), renewal.id().toString()))
                    .isEqualTo(2);
            assertThat(count(
                            "select count(*) from audit_events where entity_type = 'Certification' and entity_id in (?, ?)",
                            cert.id().toString(),
                            renewal.id().toString()))
                    .isEqualTo(4);

            // Clean up live records so other real-dataset tests keep their fixture counts.
            jdbc.update("delete from obligations where certification_id in (?, ?)", cert.id(), renewal.id());
            jdbc.update(
                    "delete from training_approvals where request_id in (select id from training_requests where provenance = 'Application submission')");
            jdbc.update("delete from training_requests where provenance = 'Application submission'");
            jdbc.update("delete from certifications where id = ?", renewal.id());
            jdbc.update("delete from certifications where id = ?", cert.id());
        } finally {
            parameters.reset(BusinessParameterService.REFERENCE_DATE, "TRAINING");
            jdbc.update("delete from approver_identities");
            engine.recompute(null);
        }
    }
}
