package com.talentflow_api.assignments.service;

import com.talentflow_api.assignments.service.AssignmentDtos.AcceptAllResult;
import com.talentflow_api.assignments.service.AssignmentDtos.AssignmentDto;
import com.talentflow_api.assignments.service.AssignmentDtos.AssignmentFilter;
import com.talentflow_api.assignments.service.AssignmentDtos.BulkAssignRequest;
import com.talentflow_api.assignments.service.AssignmentDtos.BulkAssignResult;
import com.talentflow_api.assignments.service.AssignmentDtos.CourseRef;
import com.talentflow_api.assignments.service.AssignmentDtos.CreateAssignmentRequest;
import com.talentflow_api.assignments.service.AssignmentDtos.EmployeeRef;
import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.catalogue.domain.Course;
import com.talentflow_api.catalogue.repository.CourseRepository;
import com.talentflow_api.common.audit.AuditRecord;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.common.web.PageResponse;
import com.talentflow_api.notifications.service.NotificationService;
import com.talentflow_api.notifications.service.NotificationService.NewNotification;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.repository.EmployeeRepository;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import com.talentflow_api.organization.service.EmployeeScope;
import com.talentflow_api.requests.domain.AssignmentType;
import com.talentflow_api.requests.domain.NotificationType;
import com.talentflow_api.requests.domain.RecommendationResponse;
import com.talentflow_api.requests.domain.TrainingAssignment;
import com.talentflow_api.requests.repository.TrainingAssignmentRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Interactive assignments (AT01 / AT06). Only MANDATORY assignments feed the compliance engine; recommendations and
 * voluntary enrolments stay visible to the learner but never enter the compliance denominator. Inactive courses accept
 * no new assignment or enrolment (AT10); existing assignments and obligations are kept untouched.
 */
@Service
public class AssignmentService {

    private static final String FROM = """
             from training_assignments ta
             join employees e on e.id = ta.employee_id
             left join business_units bu on bu.id = e.primary_business_unit_id
             join courses c on c.id = ta.course_id
             join learning_providers p on p.id = c.provider_id
             left join app_users au on au.id = ta.assigned_by_user_id
            """;
    private static final String SELECT = "select ta.id, ta.assignment_code, ta.assignment_type,"
            + " ta.recommendation_response, ta.assigned_date, ta.target_date, ta.provenance, ta.created_at,"
            + " e.id as e_id, e.full_name, coalesce(e.email_klx, e.email, e.client_email) as e_email,"
            + " bu.canonical_name as bu_name, c.id as c_id, c.course_code, c.title, p.code as provider, c.cost_eur,"
            + " c.active as c_active, au.email as au_email";

    /** Published after a mandatory assignment commits so compliance is recomputed outside the request transaction. */
    public record MandatoryAssignmentsChangedEvent(UUID courseId, int created) {}

    private final JdbcTemplate jdbc;
    private final TrainingAssignmentRepository assignments;
    private final CourseRepository courses;
    private final EmployeeRepository employees;
    private final AppUserRepository users;
    private final EmployeeAccessPolicy accessPolicy;
    private final EmployeeIdentityResolver identityResolver;
    private final NotificationService notifications;
    private final AuditTrail auditTrail;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public AssignmentService(
            JdbcTemplate jdbc,
            TrainingAssignmentRepository assignments,
            CourseRepository courses,
            EmployeeRepository employees,
            AppUserRepository users,
            EmployeeAccessPolicy accessPolicy,
            EmployeeIdentityResolver identityResolver,
            NotificationService notifications,
            AuditTrail auditTrail,
            ApplicationEventPublisher events,
            Clock clock) {
        this.jdbc = jdbc;
        this.assignments = assignments;
        this.courses = courses;
        this.employees = employees;
        this.users = users;
        this.accessPolicy = accessPolicy;
        this.identityResolver = identityResolver;
        this.notifications = notifications;
        this.auditTrail = auditTrail;
        this.events = events;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- reads

    @Transactional(readOnly = true)
    // S2077 reviewed: every user-supplied value is bound through a '?' JDBC parameter; only compile-time constant
    // SQL fragments (static column names, scope/filter clauses) are concatenated, never request input.
    @SuppressWarnings("java:S2077")
    public PageResponse<AssignmentDto> list(CurrentUser user, AssignmentFilter filter, int page, int size) {
        if (user.role() == AppRole.FINANCE) {
            throw forbidden("Finance has no access to learning assignments");
        }
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where ").append(scopeClause(accessPolicy.scopeFor(user), args));
        if (filter.employeeId() != null) {
            where.append(" and e.id = ?");
            args.add(filter.employeeId());
        }
        if (filter.courseId() != null) {
            where.append(" and c.id = ?");
            args.add(filter.courseId());
        }
        if (filter.assignmentType() != null && !filter.assignmentType().isBlank()) {
            where.append(" and ta.assignment_type = ?");
            args.add(parseType(filter.assignmentType()).name());
        }
        if (filter.status() != null && !filter.status().isBlank()) {
            String status = filter.status().strip().toUpperCase(Locale.ROOT);
            switch (status) {
                case "ASSIGNED" -> where.append(" and ta.assignment_type = 'MANDATORY'");
                case "ENROLLED" -> where.append(" and ta.assignment_type = 'VOLUNTARY'");
                case "PENDING" ->
                    where.append(" and ta.assignment_type = 'RECOMMENDATION'"
                            + " and coalesce(ta.recommendation_response, 'PENDING') = 'PENDING'");
                case "ACCEPTED", "DECLINED" -> {
                    where.append(" and ta.recommendation_response = ?");
                    args.add(status);
                }
                default -> throw badRequest("invalid-status", "Unknown assignment status: " + filter.status());
            }
        }
        if (filter.search() != null && !filter.search().isBlank()) {
            String like = "%" + filter.search().strip().toLowerCase(Locale.ROOT) + "%";
            where.append(" and (lower(e.full_name) like ? or lower(c.title) like ? or lower(c.course_code) like ?"
                    + " or lower(ta.assignment_code) like ?)");
            for (int i = 0; i < 4; i++) {
                args.add(like);
            }
        }
        Long total = jdbc.queryForObject("select count(*)" + FROM + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<AssignmentDto> content = jdbc.query(
                SELECT + FROM + where
                        + " order by case when ta.assignment_type = 'RECOMMENDATION'"
                        + " and coalesce(ta.recommendation_response, 'PENDING') = 'PENDING' then 0 else 1 end,"
                        + " ta.assigned_date desc, ta.created_at desc, ta.id limit ? offset ?",
                (rs, i) -> row(rs),
                pageArgs.toArray());
        long t = total == null ? 0 : total;
        return new PageResponse<>(content, page, size, t, (int) ((t + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public AssignmentDto get(UUID id) {
        List<AssignmentDto> rows = jdbc.query(SELECT + FROM + " where ta.id = ?", (rs, i) -> row(rs), id);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("Assignment", id);
        }
        return rows.getFirst();
    }

    // ---------------------------------------------------------------- writes

    /** TRAINING: bulk mandatory assignment of an active course with a target date. */
    @Transactional
    public BulkAssignResult bulkAssign(CurrentUser user, BulkAssignRequest body) {
        if (user.role() != AppRole.TRAINING) {
            throw forbidden("Only Training can bulk assign mandatory learning");
        }
        Course course = activeCourse(body.courseId());
        requireFutureOrToday(body.dueDate());
        LocalDate today = LocalDate.now(clock);
        int skippedDuplicates = 0;
        int skippedNotFound = 0;
        List<UUID> created = new ArrayList<>();
        for (UUID employeeId : new LinkedHashSet<>(body.employeeIds())) {
            Employee employee = employees.findById(employeeId).orElse(null);
            if (employee == null) {
                skippedNotFound++;
                continue;
            }
            if (hasAssignment(employee.getId(), course.getId(), AssignmentType.MANDATORY)) {
                skippedDuplicates++;
                continue;
            }
            TrainingAssignment a = newAssignment(
                    user, employee, course, AssignmentType.MANDATORY, today, body.dueDate(), "Bulk", body.notes());
            created.add(a.getId());
            notifyAssignment(a);
        }
        Map<String, Object> after = new HashMap<>();
        after.put("courseCode", course.getCourseCode());
        after.put("assignmentType", AssignmentType.MANDATORY.name());
        after.put("dueDate", body.dueDate().toString());
        after.put("requested", body.employeeIds().size());
        after.put("created", created.size());
        after.put("skippedDuplicates", skippedDuplicates);
        after.put("skippedNotFound", skippedNotFound);
        auditTrail.record(new AuditRecord(
                "ASSIGNMENT_BULK_CREATED",
                "Course",
                course.getId().toString(),
                user.role().name(),
                null,
                after,
                null,
                null,
                "Bulk mandatory assignment of " + course.getCourseCode() + " to " + created.size() + " employee(s)"));
        if (!created.isEmpty()) {
            events.publishEvent(new MandatoryAssignmentsChangedEvent(course.getId(), created.size()));
        }
        return new BulkAssignResult(
                course.getId(),
                course.getCourseCode(),
                body.employeeIds().size(),
                created.size(),
                skippedDuplicates,
                skippedNotFound,
                body.dueDate(),
                created);
    }

    /** MANAGER (direct reports only) or TRAINING: single mandatory assignment or recommendation. */
    @Transactional
    public AssignmentDto create(CurrentUser user, CreateAssignmentRequest body) {
        if (user.role() != AppRole.MANAGER && user.role() != AppRole.TRAINING) {
            throw forbidden("Only managers and Training can assign or recommend learning");
        }
        AssignmentType type = parseType(body.assignmentType());
        if (type == AssignmentType.VOLUNTARY) {
            throw badRequest("invalid-assignment-type", "Voluntary enrolment is done by the learner (self-enrol)");
        }
        if (type == AssignmentType.MANDATORY) {
            if (body.dueDate() == null) {
                throw badRequest("due-date-required", "A target date is required for a mandatory assignment");
            }
            requireFutureOrToday(body.dueDate());
        }
        Employee employee = employees
                .findById(body.employeeId())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", body.employeeId()));
        if (user.role() == AppRole.MANAGER) {
            Employee manager = identityResolver
                    .findUnique(user.email())
                    .orElseThrow(() -> forbidden("Your account is not linked to an employee record"));
            if (employee.getManager() == null
                    || !manager.getId().equals(employee.getManager().getId())) {
                throw forbidden("Managers can only assign or recommend learning to their direct reports");
            }
        }
        Course course = activeCourse(body.courseId());
        if (type == AssignmentType.MANDATORY && hasAssignment(employee.getId(), course.getId(), type)) {
            throw conflict(
                    "duplicate-assignment",
                    employee.getFullName() + " already has a mandatory assignment for " + course.getCourseCode());
        }
        if (type == AssignmentType.RECOMMENDATION && hasPendingRecommendation(employee.getId(), course.getId())) {
            throw conflict(
                    "duplicate-recommendation",
                    employee.getFullName() + " already has a pending recommendation for " + course.getCourseCode());
        }
        TrainingAssignment a = newAssignment(
                user,
                employee,
                course,
                type,
                LocalDate.now(clock),
                body.dueDate(),
                user.role() == AppRole.MANAGER ? "Manager" : "Training",
                body.notes());
        notifyAssignment(a);
        Map<String, Object> after = assignmentState(a);
        auditTrail.record(new AuditRecord(
                "ASSIGNMENT_CREATED",
                "TrainingAssignment",
                a.getId().toString(),
                user.role().name(),
                null,
                after,
                null,
                null,
                (type == AssignmentType.MANDATORY ? "Mandatory assignment " : "Recommendation ") + a.getAssignmentCode()
                        + " of " + course.getCourseCode() + " to " + employee.getFullName()));
        if (type == AssignmentType.MANDATORY) {
            events.publishEvent(new MandatoryAssignmentsChangedEvent(course.getId(), 1));
        }
        return get(a.getId());
    }

    /** EMPLOYEE: accept one of their own pending recommendations (idempotent once accepted). */
    @Transactional
    public AssignmentDto accept(CurrentUser user, UUID id) {
        Employee self = selfEmployee(user);
        TrainingAssignment a =
                assignments.findById(id).orElseThrow(() -> new ResourceNotFoundException("Assignment", id));
        if (!a.getEmployee().getId().equals(self.getId())) {
            throw new ResourceNotFoundException("Assignment", id);
        }
        if (a.getAssignmentType() != AssignmentType.RECOMMENDATION) {
            throw conflict("not-a-recommendation", "Only recommendations can be accepted");
        }
        if (a.getRecommendationResponse() == RecommendationResponse.ACCEPTED) {
            return get(id);
        }
        if (a.getRecommendationResponse() == RecommendationResponse.DECLINED) {
            throw conflict("recommendation-declined", "This recommendation was already declined");
        }
        markAccepted(user, a);
        return get(id);
    }

    /** EMPLOYEE: accept all of their pending recommendations. */
    @Transactional
    public AcceptAllResult acceptAll(CurrentUser user) {
        Employee self = selfEmployee(user);
        List<UUID> pending = jdbc.queryForList(
                "select id from training_assignments where employee_id = ? and assignment_type = 'RECOMMENDATION'"
                        + " and coalesce(recommendation_response, 'PENDING') = 'PENDING' order by assigned_date, id",
                UUID.class,
                self.getId());
        int accepted = 0;
        for (UUID id : pending) {
            TrainingAssignment a = assignments.findById(id).orElseThrow();
            markAccepted(user, a);
            accepted++;
        }
        return new AcceptAllResult(accepted);
    }

    /** Any role with a linked employee: voluntary enrolment in an active, free course (no approval, no obligation). */
    @Transactional
    public AssignmentDto selfEnrol(CurrentUser user, UUID courseId) {
        Employee self = selfEmployee(user);
        Course course = courses.findById(courseId).orElseThrow(() -> new ResourceNotFoundException("Course", courseId));
        if (!course.isActive()) {
            throw conflict(
                    "course-inactive", "Course " + course.getCourseCode() + " is inactive and closed to enrolment");
        }
        if (course.getCostEur() != null && course.getCostEur().signum() > 0) {
            throw conflict(
                    "paid-course-requires-request",
                    "Course " + course.getCourseCode() + " is paid; submit a training request for approval instead");
        }
        if (hasAssignment(self.getId(), course.getId(), AssignmentType.VOLUNTARY)) {
            throw conflict("already-enrolled", "You are already enrolled in " + course.getCourseCode());
        }
        TrainingAssignment a = newAssignment(
                user, self, course, AssignmentType.VOLUNTARY, LocalDate.now(clock), null, "Self-enrolment", null);
        auditTrail.record(new AuditRecord(
                "SELF_ENROLLED",
                "TrainingAssignment",
                a.getId().toString(),
                user.role().name(),
                null,
                assignmentState(a),
                null,
                null,
                self.getFullName() + " self-enrolled in free course " + course.getCourseCode()));
        return get(a.getId());
    }

    // ---------------------------------------------------------------- helpers

    private void markAccepted(CurrentUser user, TrainingAssignment a) {
        Map<String, Object> before = new HashMap<>();
        before.put(
                "recommendationResponse",
                a.getRecommendationResponse() == null
                        ? null
                        : a.getRecommendationResponse().name());
        a.setRecommendationResponse(RecommendationResponse.ACCEPTED);
        assignments.saveAndFlush(a);
        Map<String, Object> after = new HashMap<>();
        after.put("recommendationResponse", RecommendationResponse.ACCEPTED.name());
        after.put("assignmentCode", a.getAssignmentCode());
        auditTrail.record(new AuditRecord(
                "RECOMMENDATION_ACCEPTED",
                "TrainingAssignment",
                a.getId().toString(),
                user.role().name(),
                before,
                after,
                null,
                null,
                "Recommendation " + a.getAssignmentCode() + " accepted"));
    }

    private TrainingAssignment newAssignment(
            CurrentUser user,
            Employee employee,
            Course course,
            AssignmentType type,
            LocalDate assignedDate,
            LocalDate targetDate,
            String origin,
            String notes) {
        TrainingAssignment a = new TrainingAssignment();
        a.setAssignmentCode(newCode());
        a.setEmployee(employee);
        a.setCourse(course);
        a.setAssignmentType(type);
        a.setAssignedDate(assignedDate);
        a.setTargetDate(targetDate);
        a.setRecommendationResponse(type == AssignmentType.RECOMMENDATION ? RecommendationResponse.PENDING : null);
        users.findById(user.id())
                .or(() -> users.findByEmailIgnoreCase(user.email()))
                .ifPresent(a::setAssignedBy);
        String provenance = "Application " + origin.toLowerCase(Locale.ROOT)
                + (notes == null || notes.isBlank() ? "" : ": " + notes.strip());
        a.setProvenance(provenance.length() > 250 ? provenance.substring(0, 250) : provenance);
        return assignments.saveAndFlush(a);
    }

    private void notifyAssignment(TrainingAssignment a) {
        boolean mandatory = a.getAssignmentType() == AssignmentType.MANDATORY;
        Course c = a.getCourse();
        notifications.notify(new NewNotification(
                a.getEmployee().getId(),
                null,
                mandatory ? NotificationType.MANDATORY_ASSIGNMENT : NotificationType.RECOMMENDATION,
                (mandatory ? "Mandatory course assigned: " : "Course recommended: ") + c.getTitle(),
                mandatory
                        ? "You must complete " + c.getCourseCode() + " — " + c.getTitle() + " by " + a.getTargetDate()
                                + "."
                        : "You have a new learning recommendation: " + c.getCourseCode() + " — " + c.getTitle()
                                + ". Accept it from My Learning.",
                "TrainingAssignment",
                a.getId().toString(),
                "ASSIGNMENT:" + a.getId()));
    }

    private Course activeCourse(UUID courseId) {
        Course course = courses.findById(courseId).orElseThrow(() -> new ResourceNotFoundException("Course", courseId));
        if (!course.isActive()) {
            throw conflict(
                    "course-inactive",
                    "Course " + course.getCourseCode() + " is inactive; new assignments are blocked");
        }
        return course;
    }

    private void requireFutureOrToday(LocalDate due) {
        if (due.isBefore(LocalDate.now(clock))) {
            throw badRequest("due-date-in-past", "The target date cannot be in the past");
        }
    }

    private boolean hasAssignment(UUID employeeId, UUID courseId, AssignmentType type) {
        Long n = jdbc.queryForObject(
                "select count(*) from training_assignments where employee_id = ? and course_id = ? and assignment_type = ?",
                Long.class,
                employeeId,
                courseId,
                type.name());
        return n != null && n > 0;
    }

    private boolean hasPendingRecommendation(UUID employeeId, UUID courseId) {
        Long n = jdbc.queryForObject(
                "select count(*) from training_assignments where employee_id = ? and course_id = ?"
                        + " and assignment_type = 'RECOMMENDATION' and coalesce(recommendation_response, 'PENDING') = 'PENDING'",
                Long.class,
                employeeId,
                courseId);
        return n != null && n > 0;
    }

    private Employee selfEmployee(CurrentUser user) {
        return identityResolver
                .findUnique(user.email())
                .orElseThrow(() -> new DomainException(
                        "no-linked-employee",
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "Your account is not linked to an employee record"));
    }

    static AssignmentType parseType(String raw) {
        String v = raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
        return switch (v) {
            case "MANDATORY" -> AssignmentType.MANDATORY;
            case "RECOMMENDED", "RECOMMENDATION" -> AssignmentType.RECOMMENDATION;
            case "VOLUNTARY" -> AssignmentType.VOLUNTARY;
            default -> throw badRequest("invalid-assignment-type", "Unknown assignment type: " + raw);
        };
    }

    private static String scopeClause(EmployeeScope scope, List<Object> args) {
        return switch (scope) {
            case EmployeeScope.All ignored -> "true";
            case EmployeeScope.Self self -> {
                args.add(self.employeeId());
                yield "e.id = ?";
            }
            case EmployeeScope.Team team -> {
                args.add(team.managerId());
                args.add(team.managerId());
                yield "(e.id = ? or e.manager_id = ?)";
            }
            case EmployeeScope.Nobody ignored -> "false";
        };
    }

    private static Map<String, Object> assignmentState(TrainingAssignment a) {
        Map<String, Object> m = new HashMap<>();
        m.put("assignmentCode", a.getAssignmentCode());
        m.put("employeeId", a.getEmployee().getId().toString());
        m.put("courseCode", a.getCourse().getCourseCode());
        m.put("assignmentType", a.getAssignmentType().name());
        m.put("targetDate", a.getTargetDate() == null ? null : a.getTargetDate().toString());
        m.put(
                "recommendationResponse",
                a.getRecommendationResponse() == null
                        ? null
                        : a.getRecommendationResponse().name());
        return m;
    }

    private static AssignmentDto row(ResultSet rs) throws SQLException {
        String type = rs.getString("assignment_type");
        String response = rs.getString("recommendation_response");
        String status = switch (type) {
            case "MANDATORY" -> "ASSIGNED";
            case "VOLUNTARY" -> "ENROLLED";
            default -> response == null ? "PENDING" : response;
        };
        Timestamp created = rs.getTimestamp("created_at");
        java.math.BigDecimal cost = rs.getBigDecimal("cost_eur");
        return new AssignmentDto(
                rs.getObject("id", UUID.class),
                rs.getString("assignment_code"),
                new EmployeeRef(
                        rs.getObject("e_id", UUID.class),
                        rs.getString("full_name"),
                        rs.getString("e_email"),
                        rs.getString("bu_name")),
                new CourseRef(
                        rs.getObject("c_id", UUID.class),
                        rs.getString("course_code"),
                        rs.getString("title"),
                        rs.getString("provider"),
                        cost,
                        cost != null && cost.signum() > 0,
                        rs.getBoolean("c_active")),
                type,
                status,
                response,
                rs.getObject("assigned_date", LocalDate.class),
                rs.getObject("target_date", LocalDate.class),
                rs.getString("au_email"),
                rs.getString("provenance"),
                "MANDATORY".equals(type),
                created == null ? null : created.toInstant());
    }

    private static String newCode() {
        byte[] bytes = new byte[5];
        ThreadLocalRandom.current().nextBytes(bytes);
        return "ASG-" + HexFormat.of().withUpperCase().formatHex(bytes);
    }

    private static DomainException forbidden(String message) {
        return new DomainException("not-allowed", HttpStatus.FORBIDDEN, message);
    }

    private static DomainException conflict(String code, String message) {
        return new DomainException(code, HttpStatus.CONFLICT, message);
    }

    private static DomainException badRequest(String code, String message) {
        return new DomainException(code, HttpStatus.BAD_REQUEST, message);
    }
}
