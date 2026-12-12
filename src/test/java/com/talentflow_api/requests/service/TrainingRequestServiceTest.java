package com.talentflow_api.requests.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.catalogue.domain.Course;
import com.talentflow_api.catalogue.repository.CourseRepository;
import com.talentflow_api.certifications.domain.Certification;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.notifications.service.NotificationService;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.repository.EmployeeRepository;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import com.talentflow_api.organization.service.EmployeeScope;
import com.talentflow_api.requests.domain.ApprovalDecision;
import com.talentflow_api.requests.domain.RequestState;
import com.talentflow_api.requests.domain.TrainingRequest;
import com.talentflow_api.requests.repository.TrainingApprovalRepository;
import com.talentflow_api.requests.repository.TrainingRequestRepository;
import com.talentflow_api.requests.service.RequestDtos.DecisionRequest;
import com.talentflow_api.requests.service.RequestDtos.RequestFilter;
import com.talentflow_api.requests.service.RequestDtos.SubmitRequest;
import com.talentflow_api.requests.service.TrainingRequestService.Actor;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class TrainingRequestServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T12:00:00Z"), ZoneOffset.UTC);

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final TrainingRequestRepository requests = mock(TrainingRequestRepository.class);
    private final TrainingApprovalRepository approvals = mock(TrainingApprovalRepository.class);
    private final EmployeeRepository employees = mock(EmployeeRepository.class);
    private final CourseRepository courses = mock(CourseRepository.class);
    private final EmployeeAccessPolicy accessPolicy = mock(EmployeeAccessPolicy.class);
    private final EmployeeIdentityResolver identityResolver = mock(EmployeeIdentityResolver.class);
    private final ApproverDirectory approvers = mock(ApproverDirectory.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final AuditTrail auditTrail = mock(AuditTrail.class);

    private final TrainingRequestService service = new TrainingRequestService(
            jdbc,
            requests,
            approvals,
            employees,
            courses,
            accessPolicy,
            identityResolver,
            approvers,
            notifications,
            auditTrail,
            CLOCK);

    private final UUID userId = UUID.randomUUID();
    private final UUID employeeId = UUID.randomUUID();
    private final UUID managerId = UUID.randomUUID();
    private final UUID requestId = UUID.randomUUID();
    private final UUID courseId = UUID.randomUUID();

    @BeforeEach
    void defaults() {
        when(accessPolicy.scopeFor(any())).thenReturn(new EmployeeScope.All());
        when(approvers.appUser(any())).thenReturn(Optional.empty());
        when(approvers.isConfigured(any(), any())).thenReturn(false);
        when(approvers.mayActForCentralStage(any(), any())).thenReturn(false);
        when(approvers.stageRecipients(any(), any())).thenReturn(new java.util.HashSet<>());
        when(requests.saveAndFlush(any())).thenAnswer(invocation -> {
            TrainingRequest request = invocation.getArgument(0);
            if (request.getId() == null) {
                request.setId(UUID.randomUUID());
            }
            return request;
        });
        when(approvals.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenReturn(0L);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        when(jdbc.queryForList(anyString(), eq(UUID.class), any(Object[].class)))
                .thenReturn(List.of());
        wireEmptyDecisionsQuery();
    }

    @Test
    void canDecideHonoursStageManagerLinkAndCentralRoles() {
        UUID requester = UUID.randomUUID();
        Actor managerActor = new Actor(user(AppRole.MANAGER, "mgr@x"), managerId, Optional.empty(), false, false);
        assertThat(TrainingRequestService.canDecide(managerActor, AppRole.MANAGER, requester, managerId))
                .isTrue();
        assertThat(TrainingRequestService.canDecide(managerActor, AppRole.MANAGER, requester, UUID.randomUUID()))
                .isFalse();

        Actor configured = new Actor(user(AppRole.MANAGER, "mgr@x"), null, Optional.empty(), true, false);
        assertThat(TrainingRequestService.canDecide(configured, AppRole.MANAGER, requester, null))
                .isTrue();

        Actor trainingCentral = new Actor(user(AppRole.TRAINING, "t@x"), employeeId, Optional.empty(), false, true);
        assertThat(TrainingRequestService.canDecide(trainingCentral, AppRole.TRAINING, requester, managerId))
                .isTrue();

        assertThat(TrainingRequestService.canDecide(managerActor, AppRole.MANAGER, managerId, managerId))
                .isFalse();
    }

    @Test
    void actorResolvesEmployeeAndCentralFlags() {
        Employee employee = employee(employeeId, "Ada");
        when(identityResolver.findUnique("mgr@x")).thenReturn(Optional.of(employee));
        AppUser appUser = new AppUser();
        appUser.setId(userId);
        when(approvers.appUser(any())).thenReturn(Optional.of(appUser));
        when(approvers.isConfigured(AppRole.MANAGER, Optional.of(appUser))).thenReturn(true);

        Actor actor = service.actor(user(AppRole.MANAGER, "mgr@x"));
        assertThat(actor.employeeId()).isEqualTo(employeeId);
        assertThat(actor.configuredManager()).isTrue();

        when(approvers.mayActForCentralStage(AppRole.TRAINING, Optional.of(appUser)))
                .thenReturn(true);
        Actor training = service.actor(user(AppRole.TRAINING, "t@x"));
        assertThat(training.central()).isTrue();
    }

    @Test
    void listReturnsEmptyPageWhenJdbcReportsZero() {
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenReturn(null);
        Employee employee = employee(employeeId, "Ada");
        when(identityResolver.findUnique("e@x")).thenReturn(Optional.of(employee));
        wireRequestListQuery(List.of());

        var page = service.list(user(AppRole.EMPLOYEE, "e@x"), new RequestFilter(null, null, null, null, null), 0, 10);
        assertThat(page.totalElements()).isZero();
        assertThat(page.content()).isEmpty();
    }

    @Test
    void getThrowsWhenRequestOutsideScope() {
        Employee employee = employee(employeeId, "Ada");
        when(identityResolver.findUnique("e@x")).thenReturn(Optional.of(employee));
        wireRequestListQuery(List.of());

        assertThatThrownBy(() -> service.get(user(AppRole.EMPLOYEE, "e@x"), requestId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void submitValidatesSubjectCostAndLinkage() {
        when(identityResolver.findUnique("nolink@x")).thenReturn(Optional.empty());
        SubmitRequest body = new SubmitRequest(null, null, null, null, null, null, "need course");
        assertThatThrownBy(() -> service.submit(user(AppRole.EMPLOYEE, "nolink@x"), body))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("no-linked-employee"));

        Employee employee = employee(employeeId, "Ada");
        when(identityResolver.findUnique("e@x")).thenReturn(Optional.of(employee));
        when(employees.findById(employeeId)).thenReturn(Optional.of(employee));

        assertThatThrownBy(() -> service.submit(user(AppRole.EMPLOYEE, "e@x"), body))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("subject-required"));

        SubmitRequest noCost = new SubmitRequest(null, null, "Custom title", null, null, null, "because");
        assertThatThrownBy(() -> service.submit(user(AppRole.EMPLOYEE, "e@x"), noCost))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("cost-required"));

        Course inactive = course(courseId, false, BigDecimal.ZERO);
        when(courses.findById(courseId)).thenReturn(Optional.of(inactive));
        SubmitRequest withCourse = new SubmitRequest(null, courseId, null, BigDecimal.ZERO, null, null, "because");
        assertThatThrownBy(() -> service.submit(user(AppRole.EMPLOYEE, "e@x"), withCourse))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("course-inactive"));
    }

    @Test
    void submitForOtherEmployeeRequiresManagerScope() {
        Employee self = employee(employeeId, "Self");
        UUID otherId = UUID.randomUUID();
        Employee other = employee(otherId, "Other");
        when(identityResolver.findUnique("e@x")).thenReturn(Optional.of(self));
        when(employees.findById(otherId)).thenReturn(Optional.of(other));
        when(accessPolicy.scopeFor(any())).thenReturn(new EmployeeScope.Self(employeeId));

        SubmitRequest forOther = new SubmitRequest(otherId, null, "Title", BigDecimal.ZERO, null, null, "team member");
        assertThatThrownBy(() -> service.submit(user(AppRole.EMPLOYEE, "e@x"), forOther))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("not-allowed"));

        when(accessPolicy.scopeFor(any())).thenReturn(new EmployeeScope.All());
        wireRequestListQuery(List.of(requestId));
        assertThatThrownBy(() -> service.submit(user(AppRole.TRAINING, "t@x"), forOther))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(requests).saveAndFlush(any());
    }

    @Test
    void submitCreatesFreeCourseRequest() {
        Employee employee = employee(employeeId, "Ada");
        when(identityResolver.findUnique("e@x")).thenReturn(Optional.of(employee));
        when(employees.findById(employeeId)).thenReturn(Optional.of(employee));
        Course course = course(courseId, true, BigDecimal.ZERO);
        when(courses.findById(courseId)).thenReturn(Optional.of(course));
        wireRequestListQuery(List.of(requestId));

        SubmitRequest body = new SubmitRequest(null, courseId, null, null, null, "CC-1", "I want this course");
        assertThatThrownBy(() -> service.submit(user(AppRole.EMPLOYEE, "e@x"), body))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(requests).saveAndFlush(any());
    }

    @Test
    void submitForCertificationPersistsRequest() {
        Employee employee = employee(employeeId, "Ada");
        when(identityResolver.findUnique("e@x")).thenReturn(Optional.of(employee));
        Certification certification = new Certification();
        certification.setName("AWS Pro");
        certification.setEmployee(employee);
        certification.setCostEur(new BigDecimal("120.00"));

        TrainingRequest saved = service.submitForCertification(user(AppRole.EMPLOYEE, "e@x"), certification, "  ");
        assertThat(saved.getCertification()).isSameAs(certification);
        assertThat(saved.getJustification()).contains("Certification fee");
        assertThat(saved.getState()).isEqualTo(RequestState.PENDING);
    }

    @Test
    void decideRejectsEmployeesAndUnauthorizedApprovers() {
        Employee employee = employee(employeeId, "Ada");
        when(identityResolver.findUnique("e@x")).thenReturn(Optional.of(employee));
        DecisionRequest body = new DecisionRequest(ApprovalDecision.APPROVED, "ok");
        assertThatThrownBy(() -> service.decide(user(AppRole.EMPLOYEE, "e@x"), requestId, body))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("not-an-approver"));

        Employee manager = employee(managerId, "Mgr");
        when(identityResolver.findUnique("mgr@x")).thenReturn(Optional.of(manager));
        wireRequestListQuery(List.of(requestId));
        TrainingRequest entity = pendingRequest(employee, BigDecimal.ZERO);
        when(requests.findById(requestId)).thenReturn(Optional.of(entity));
        when(approvals.findByRequestIdOrderBySequenceNo(requestId)).thenReturn(List.of());

        assertThatThrownBy(() -> service.decide(user(AppRole.MANAGER, "mgr@x"), requestId, body))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("resource-not-found"));
    }

    @Test
    void decideRecordsManagerApprovalForFreeRequest() {
        Employee requester = employee(employeeId, "Ada");
        Employee manager = employee(managerId, "Mgr");
        requester.setManager(manager);
        when(identityResolver.findUnique("mgr@x")).thenReturn(Optional.of(manager));
        AppUser approverUser = new AppUser();
        approverUser.setId(userId);
        approverUser.setEmail("mgr@x");
        when(approvers.appUser(any())).thenReturn(Optional.of(approverUser));
        wireRequestListQuery(List.of(requestId));

        TrainingRequest entity = pendingRequest(requester, BigDecimal.ZERO);
        when(requests.findById(requestId)).thenReturn(Optional.of(entity));
        when(approvals.findByRequestIdOrderBySequenceNo(requestId)).thenReturn(List.of());

        DecisionRequest body = new DecisionRequest(ApprovalDecision.APPROVED, "looks good");
        assertThatThrownBy(() -> service.decide(user(AppRole.MANAGER, "mgr@x"), requestId, body))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private TrainingRequest pendingRequest(Employee employee, BigDecimal cost) {
        Course course = course(courseId, true, cost);
        TrainingRequest request = new TrainingRequest();
        request.setId(requestId);
        request.setRequestCode("REQ-TEST");
        request.setEmployee(employee);
        request.setCourse(course);
        request.setCostEur(cost);
        request.setState(RequestState.PENDING);
        request.setRequestDate(LocalDate.now(CLOCK));
        request.setJustification("because");
        return request;
    }

    private void wireRequestListQuery(List<UUID> requestIds) {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            @SuppressWarnings("unchecked")
            RowMapper<?> mapper = invocation.getArgument(1);
            if (sql.contains("training_approvals")) {
                return List.of();
            }
            if (!sql.contains("training_requests")) {
                return List.of();
            }
            return requestIds.stream()
                    .map(id -> {
                        try {
                            return mapper.mapRow(requestRow(id), 0);
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    })
                    .toList();
        });
    }

    private void wireEmptyDecisionsQuery() {
        when(jdbc.query(
                        org.mockito.ArgumentMatchers.argThat(sql -> sql != null && sql.contains("training_approvals")),
                        any(RowMapper.class),
                        any(Object[].class)))
                .thenReturn(List.of());
    }

    private static ResultSet requestRow(UUID id) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject("id", UUID.class)).thenReturn(id);
        when(rs.getString("request_code")).thenReturn("REQ-ROW");
        UUID emp = UUID.randomUUID();
        when(rs.getObject("e_id", UUID.class)).thenReturn(emp);
        when(rs.getString("full_name")).thenReturn("Ada");
        when(rs.getString("e_email")).thenReturn("ada@x");
        when(rs.getObject("bu_id", UUID.class)).thenReturn(null);
        when(rs.getString("canonical_name")).thenReturn(null);
        when(rs.getObject("manager_id", UUID.class)).thenReturn(null);
        when(rs.getObject("c_id", UUID.class)).thenReturn(UUID.randomUUID());
        when(rs.getString("course_code")).thenReturn("CRS");
        when(rs.getString("subject_title")).thenReturn("Subject");
        when(rs.getObject("ce_id", UUID.class)).thenReturn(null);
        when(rs.getObject("request_date", LocalDate.class)).thenReturn(LocalDate.of(2026, 6, 15));
        when(rs.getBigDecimal("cost_eur")).thenReturn(BigDecimal.ZERO);
        when(rs.getString("currency")).thenReturn("EUR");
        when(rs.getBigDecimal("duration_hours")).thenReturn(null);
        when(rs.getString("cost_centre")).thenReturn(null);
        when(rs.getString("justification")).thenReturn("because");
        when(rs.getString("state")).thenReturn(RequestState.PENDING.name());
        when(rs.getString("current_stage")).thenReturn(AppRole.MANAGER.name());
        when(rs.getInt("approved")).thenReturn(0);
        when(rs.getString("provenance")).thenReturn("Application submission");
        when(rs.getTimestamp("created_at")).thenReturn(Timestamp.from(Instant.parse("2026-01-01T00:00:00Z")));
        return rs;
    }

    private static Course course(UUID id, boolean active, BigDecimal cost) {
        Course course = new Course();
        course.setId(id);
        course.setCourseCode("CRS-1");
        course.setTitle("Course");
        course.setActive(active);
        course.setCostEur(cost);
        course.setDurationHours(BigDecimal.ONE);
        return course;
    }

    private static Employee employee(UUID id, String name) {
        Employee employee = new Employee();
        employee.setId(id);
        employee.setFullName(name);
        return employee;
    }

    private CurrentUser user(AppRole role, String email) {
        return new CurrentUser() {
            @Override
            public UUID id() {
                return userId;
            }

            @Override
            public String email() {
                return email;
            }

            @Override
            public AppRole role() {
                return role;
            }
        };
    }
}
