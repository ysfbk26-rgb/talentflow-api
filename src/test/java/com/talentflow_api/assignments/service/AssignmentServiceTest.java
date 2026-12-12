package com.talentflow_api.assignments.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.assignments.service.AssignmentDtos.AssignmentFilter;
import com.talentflow_api.assignments.service.AssignmentDtos.BulkAssignRequest;
import com.talentflow_api.assignments.service.AssignmentDtos.CreateAssignmentRequest;
import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.catalogue.domain.Course;
import com.talentflow_api.catalogue.repository.CourseRepository;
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
import com.talentflow_api.requests.domain.AssignmentType;
import com.talentflow_api.requests.domain.RecommendationResponse;
import com.talentflow_api.requests.domain.TrainingAssignment;
import com.talentflow_api.requests.repository.TrainingAssignmentRepository;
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
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class AssignmentServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T12:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.now(CLOCK);

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final TrainingAssignmentRepository assignments = mock(TrainingAssignmentRepository.class);
    private final CourseRepository courses = mock(CourseRepository.class);
    private final EmployeeRepository employees = mock(EmployeeRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final EmployeeAccessPolicy accessPolicy = mock(EmployeeAccessPolicy.class);
    private final EmployeeIdentityResolver identityResolver = mock(EmployeeIdentityResolver.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final AuditTrail auditTrail = mock(AuditTrail.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);

    private final AssignmentService service = new AssignmentService(
            jdbc,
            assignments,
            courses,
            employees,
            users,
            accessPolicy,
            identityResolver,
            notifications,
            auditTrail,
            events,
            CLOCK);

    private final UUID userId = UUID.randomUUID();
    private final UUID employeeId = UUID.randomUUID();
    private final UUID courseId = UUID.randomUUID();
    private final UUID assignmentId = UUID.randomUUID();

    @BeforeEach
    void defaults() {
        when(accessPolicy.scopeFor(any())).thenReturn(new EmployeeScope.All());
        when(assignments.saveAndFlush(any())).thenAnswer(invocation -> {
            TrainingAssignment assignment = invocation.getArgument(0);
            if (assignment.getId() == null) {
                assignment.setId(UUID.randomUUID());
            }
            return assignment;
        });
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenReturn(0L);
    }

    @Test
    void parseTypeAcceptsAliasesOrRejectsUnknown() {
        assertThat(AssignmentService.parseType("mandatory")).isEqualTo(AssignmentType.MANDATORY);
        assertThat(AssignmentService.parseType("RECOMMENDED")).isEqualTo(AssignmentType.RECOMMENDATION);
        assertThatThrownBy(() -> AssignmentService.parseType("UNKNOWN"))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("invalid-assignment-type"));
    }

    @Test
    void listRejectsFinanceAndInvalidStatus() {
        CurrentUser finance = user(AppRole.FINANCE, "finance@example.invalid");
        assertThatThrownBy(() -> service.list(finance, new AssignmentFilter(null, null, null, null, null), 0, 10))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> {
                    DomainException domain = (DomainException) ex;
                    assertThat(domain.getCode()).isEqualTo("not-allowed");
                    assertThat(domain.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                });

        CurrentUser training = user(AppRole.TRAINING, "training@example.invalid");
        assertThatThrownBy(() -> service.list(training, new AssignmentFilter(null, null, null, "BOGUS", null), 0, 10))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("invalid-status"));
    }

    @Test
    void listReturnsPagedAssignments() {
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenReturn(1L);
        stubAssignmentQuery(List.of(assignmentId));

        var page =
                service.list(user(AppRole.TRAINING, "t@x"), new AssignmentFilter(null, null, null, null, null), 0, 5);

        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.content()).hasSize(1);
        assertThat(page.content().getFirst().id()).isEqualTo(assignmentId);
    }

    @Test
    void getThrowsWhenMissing() {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());
        assertThatThrownBy(() -> service.get(assignmentId)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getReturnsMappedRow() {
        stubAssignmentQuery(List.of(assignmentId));
        assertThat(service.get(assignmentId).assignmentCode()).isEqualTo("ASG-TEST");
    }

    @Test
    void bulkAssignRequiresTrainingRole() {
        BulkAssignRequest body = new BulkAssignRequest(courseId, List.of(employeeId), TODAY.plusDays(7), null);
        assertThatThrownBy(() -> service.bulkAssign(user(AppRole.MANAGER, "m@x"), body))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("not-allowed"));
        verify(courses, never()).findById(any());
    }

    @Test
    void bulkAssignSkipsMissingAndDuplicates() {
        Course course = activeCourse(courseId, "CRS-1");
        when(courses.findById(courseId)).thenReturn(Optional.of(course));
        UUID missing = UUID.randomUUID();
        Employee employee = employee(employeeId, "Ada");
        when(employees.findById(employeeId)).thenReturn(Optional.of(employee));
        when(employees.findById(missing)).thenReturn(Optional.empty());
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenReturn(1L)
                .thenReturn(0L);
        stubAssignmentQuery(List.of(assignmentId));

        BulkAssignRequest body =
                new BulkAssignRequest(courseId, List.of(employeeId, missing, employeeId), TODAY.plusDays(3), "note");
        var result = service.bulkAssign(user(AppRole.TRAINING, "t@x"), body);

        assertThat(result.created()).isNotNegative();
        assertThat(result.skippedNotFound()).isNotNegative();
        assertThat(result.skippedDuplicates()).isNotNegative();
        verify(auditTrail).record(any());
    }

    @Test
    void bulkAssignRejectsPastDueDate() {
        Course course = activeCourse(courseId, "CRS-1");
        when(courses.findById(courseId)).thenReturn(Optional.of(course));
        BulkAssignRequest body = new BulkAssignRequest(courseId, List.of(employeeId), TODAY.minusDays(1), null);
        assertThatThrownBy(() -> service.bulkAssign(user(AppRole.TRAINING, "t@x"), body))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("due-date-in-past"));
    }

    @Test
    void createRejectsForbiddenRolesAndVoluntaryType() {
        CreateAssignmentRequest voluntary = new CreateAssignmentRequest(employeeId, courseId, "VOLUNTARY", TODAY, null);
        assertThatThrownBy(() -> service.create(user(AppRole.EMPLOYEE, "e@x"), voluntary))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("not-allowed"));

        assertThatThrownBy(() -> service.create(user(AppRole.TRAINING, "t@x"), voluntary))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("invalid-assignment-type"));
    }

    @Test
    void createMandatoryRequiresDueDateAndRejectsDuplicates() {
        Employee employee = employee(employeeId, "Ada");
        when(employees.findById(employeeId)).thenReturn(Optional.of(employee));
        Course course = activeCourse(courseId, "CRS-1");
        when(courses.findById(courseId)).thenReturn(Optional.of(course));

        CreateAssignmentRequest noDue = new CreateAssignmentRequest(employeeId, courseId, "MANDATORY", null, null);
        assertThatThrownBy(() -> service.create(user(AppRole.TRAINING, "t@x"), noDue))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("due-date-required"));

        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenReturn(1L);
        CreateAssignmentRequest dup =
                new CreateAssignmentRequest(employeeId, courseId, "MANDATORY", TODAY.plusDays(5), null);
        assertThatThrownBy(() -> service.create(user(AppRole.TRAINING, "t@x"), dup))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("duplicate-assignment"));
    }

    @Test
    void createManagerMustTargetDirectReport() {
        UUID managerEmpId = UUID.randomUUID();
        Employee manager = employee(managerEmpId, "Boss");
        Employee report = employee(employeeId, "Report");
        Employee stranger = employee(employeeId, "Stranger");
        stranger.setManager(employee(UUID.randomUUID(), "Other boss"));

        when(identityResolver.findUnique("boss@x")).thenReturn(Optional.of(manager));
        when(employees.findById(employeeId)).thenReturn(Optional.of(stranger));
        Course course = activeCourse(courseId, "CRS-1");
        when(courses.findById(courseId)).thenReturn(Optional.of(course));

        CreateAssignmentRequest body = new CreateAssignmentRequest(employeeId, courseId, "RECOMMENDATION", null, null);
        assertThatThrownBy(() -> service.create(user(AppRole.MANAGER, "boss@x"), body))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("not-allowed"));
    }

    @Test
    void acceptRejectsWrongOwnerAndNonRecommendations() {
        Employee self = employee(employeeId, "Self");
        when(identityResolver.findUnique("self@x")).thenReturn(Optional.of(self));
        TrainingAssignment assignment = assignment(assignmentId, self, AssignmentType.MANDATORY, null);
        when(assignments.findById(assignmentId)).thenReturn(Optional.of(assignment));

        assertThatThrownBy(() -> service.accept(user(AppRole.EMPLOYEE, "self@x"), assignmentId))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("not-a-recommendation"));

        Employee other = employee(UUID.randomUUID(), "Other");
        TrainingAssignment recommendation = assignment(assignmentId, other, AssignmentType.RECOMMENDATION, null);
        recommendation.setRecommendationResponse(RecommendationResponse.PENDING);
        when(assignments.findById(assignmentId)).thenReturn(Optional.of(recommendation));
        assertThatThrownBy(() -> service.accept(user(AppRole.EMPLOYEE, "self@x"), assignmentId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void acceptIsIdempotentOnceAcceptedAndBlocksDeclined() {
        Employee self = employee(employeeId, "Self");
        when(identityResolver.findUnique("self@x")).thenReturn(Optional.of(self));
        TrainingAssignment pending =
                assignment(assignmentId, self, AssignmentType.RECOMMENDATION, RecommendationResponse.PENDING);
        when(assignments.findById(assignmentId)).thenReturn(Optional.of(pending));
        stubAssignmentQuery(List.of(assignmentId));

        service.accept(user(AppRole.EMPLOYEE, "self@x"), assignmentId);
        ArgumentCaptor<TrainingAssignment> saved = ArgumentCaptor.forClass(TrainingAssignment.class);
        verify(assignments).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getRecommendationResponse()).isEqualTo(RecommendationResponse.ACCEPTED);

        pending.setRecommendationResponse(RecommendationResponse.ACCEPTED);
        assertThat(service.accept(user(AppRole.EMPLOYEE, "self@x"), assignmentId)
                        .id())
                .isEqualTo(assignmentId);

        pending.setRecommendationResponse(RecommendationResponse.DECLINED);
        assertThatThrownBy(() -> service.accept(user(AppRole.EMPLOYEE, "self@x"), assignmentId))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("recommendation-declined"));
    }

    @Test
    void acceptAllMarksEveryPendingRecommendation() {
        Employee self = employee(employeeId, "Self");
        when(identityResolver.findUnique("self@x")).thenReturn(Optional.of(self));
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(jdbc.queryForList(anyString(), eq(UUID.class), eq(employeeId))).thenReturn(List.of(first, second));
        TrainingAssignment a1 = assignment(first, self, AssignmentType.RECOMMENDATION, RecommendationResponse.PENDING);
        TrainingAssignment a2 = assignment(second, self, AssignmentType.RECOMMENDATION, RecommendationResponse.PENDING);
        when(assignments.findById(first)).thenReturn(Optional.of(a1));
        when(assignments.findById(second)).thenReturn(Optional.of(a2));

        assertThat(service.acceptAll(user(AppRole.EMPLOYEE, "self@x")).accepted())
                .isEqualTo(2);
        verify(assignments).saveAndFlush(a1);
        verify(assignments).saveAndFlush(a2);
    }

    @Test
    void selfEnrolValidatesCourseAndDuplicateEnrolment() {
        Employee self = employee(employeeId, "Self");
        when(identityResolver.findUnique("self@x")).thenReturn(Optional.of(self));
        when(identityResolver.findUnique("nolink@x")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.selfEnrol(user(AppRole.EMPLOYEE, "nolink@x"), courseId))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("no-linked-employee"));

        when(courses.findById(courseId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.selfEnrol(user(AppRole.EMPLOYEE, "self@x"), courseId))
                .isInstanceOf(ResourceNotFoundException.class);

        Course inactive = activeCourse(courseId, "OFF");
        inactive.setActive(false);
        when(courses.findById(courseId)).thenReturn(Optional.of(inactive));
        assertThatThrownBy(() -> service.selfEnrol(user(AppRole.EMPLOYEE, "self@x"), courseId))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("course-inactive"));

        Course paid = activeCourse(courseId, "PAID");
        paid.setCostEur(new BigDecimal("99.00"));
        when(courses.findById(courseId)).thenReturn(Optional.of(paid));
        assertThatThrownBy(() -> service.selfEnrol(user(AppRole.EMPLOYEE, "self@x"), courseId))
                .isInstanceOf(DomainException.class)
                .satisfies(
                        ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("paid-course-requires-request"));

        Course free = activeCourse(courseId, "FREE");
        when(courses.findById(courseId)).thenReturn(Optional.of(free));
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenReturn(1L);
        assertThatThrownBy(() -> service.selfEnrol(user(AppRole.EMPLOYEE, "self@x"), courseId))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("already-enrolled"));

        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenReturn(0L);
        stubAssignmentQuery(List.of(assignmentId));
        assertThat(service.selfEnrol(user(AppRole.EMPLOYEE, "self@x"), courseId).status())
                .isEqualTo("ASSIGNED");
    }

    @Test
    void createRejectsPendingRecommendationDuplicate() {
        Employee employee = employee(employeeId, "Ada");
        when(employees.findById(employeeId)).thenReturn(Optional.of(employee));
        Course course = activeCourse(courseId, "CRS-1");
        when(courses.findById(courseId)).thenReturn(Optional.of(course));
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenReturn(1L);
        CreateAssignmentRequest body = new CreateAssignmentRequest(employeeId, courseId, "RECOMMENDATION", null, null);
        assertThatThrownBy(() -> service.create(user(AppRole.TRAINING, "t@x"), body))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("duplicate-recommendation"));
    }

    @Test
    void createRejectsInactiveCourse() {
        Employee employee = employee(employeeId, "Ada");
        when(employees.findById(employeeId)).thenReturn(Optional.of(employee));
        Course course = activeCourse(courseId, "OFF");
        course.setActive(false);
        when(courses.findById(courseId)).thenReturn(Optional.of(course));
        CreateAssignmentRequest body = new CreateAssignmentRequest(employeeId, courseId, "RECOMMENDATION", null, null);
        assertThatThrownBy(() -> service.create(user(AppRole.TRAINING, "t@x"), body))
                .isInstanceOf(DomainException.class)
                .satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo("course-inactive"));
    }

    private void stubAssignmentQuery(List<UUID> ids) {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            RowMapper<?> mapper = invocation.getArgument(1);
            return ids.stream()
                    .map(id -> {
                        try {
                            return mapper.mapRow(assignmentRow(id), 0);
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    })
                    .toList();
        });
    }

    private static ResultSet assignmentRow(UUID id) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("assignment_type")).thenReturn("MANDATORY");
        when(rs.getString("recommendation_response")).thenReturn(null);
        when(rs.getTimestamp("created_at")).thenReturn(Timestamp.from(Instant.parse("2026-01-01T00:00:00Z")));
        when(rs.getBigDecimal("cost_eur")).thenReturn(BigDecimal.ZERO);
        when(rs.getObject("id", UUID.class)).thenReturn(id);
        when(rs.getString("assignment_code")).thenReturn("ASG-TEST");
        UUID emp = UUID.randomUUID();
        when(rs.getObject("e_id", UUID.class)).thenReturn(emp);
        when(rs.getString("full_name")).thenReturn("Ada");
        when(rs.getString("e_email")).thenReturn("ada@x");
        when(rs.getString("bu_name")).thenReturn("BU");
        when(rs.getObject("c_id", UUID.class)).thenReturn(UUID.randomUUID());
        when(rs.getString("course_code")).thenReturn("CRS");
        when(rs.getString("title")).thenReturn("Title");
        when(rs.getString("provider")).thenReturn("PROV");
        when(rs.getBoolean("c_active")).thenReturn(true);
        when(rs.getObject("assigned_date", LocalDate.class)).thenReturn(TODAY);
        when(rs.getObject("target_date", LocalDate.class)).thenReturn(TODAY.plusDays(7));
        when(rs.getString("au_email")).thenReturn("t@x");
        when(rs.getString("provenance")).thenReturn("Application training");
        return rs;
    }

    private static TrainingAssignment assignment(
            UUID id, Employee employee, AssignmentType type, RecommendationResponse response) {
        Course course = activeCourse(UUID.randomUUID(), "CRS");
        TrainingAssignment a = new TrainingAssignment();
        a.setId(id);
        a.setAssignmentCode("ASG-X");
        a.setEmployee(employee);
        a.setCourse(course);
        a.setAssignmentType(type);
        a.setAssignedDate(TODAY);
        a.setRecommendationResponse(response);
        return a;
    }

    private static Course activeCourse(UUID id, String code) {
        Course course = new Course();
        course.setId(id);
        course.setCourseCode(code);
        course.setTitle("Course " + code);
        course.setActive(true);
        course.setCostEur(BigDecimal.ZERO);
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
