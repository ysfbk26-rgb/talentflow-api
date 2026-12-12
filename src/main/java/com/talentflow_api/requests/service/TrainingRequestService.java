package com.talentflow_api.requests.service;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.catalogue.domain.Course;
import com.talentflow_api.catalogue.repository.CourseRepository;
import com.talentflow_api.certifications.domain.Certification;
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
import com.talentflow_api.requests.domain.NotificationType;
import com.talentflow_api.requests.domain.RequestState;
import com.talentflow_api.requests.domain.TrainingApproval;
import com.talentflow_api.requests.domain.TrainingRequest;
import com.talentflow_api.requests.repository.TrainingApprovalRepository;
import com.talentflow_api.requests.repository.TrainingRequestRepository;
import com.talentflow_api.requests.service.RequestDtos.DecisionDto;
import com.talentflow_api.requests.service.RequestDtos.DecisionRequest;
import com.talentflow_api.requests.service.RequestDtos.EmployeeRef;
import com.talentflow_api.requests.service.RequestDtos.RequestDto;
import com.talentflow_api.requests.service.RequestDtos.RequestFilter;
import com.talentflow_api.requests.service.RequestDtos.SubmitRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Training request submission, role-scoped queries and the fixed sequential approval workflow. */
@Service
public class TrainingRequestService {

    static final String STAGE =
            "(case when r.state = 'PENDING' then case coalesce(ac.approved, 0) when 0 then 'MANAGER'"
                    + " when 1 then 'TRAINING' else 'FINANCE' end end)";

    private static final String FROM = """
             from training_requests r
             join employees e on e.id = r.employee_id
             left join business_units bu on bu.id = e.primary_business_unit_id
             left join courses c on c.id = r.course_id
             left join certifications ce on ce.id = r.certification_id
             left join lateral (select count(*) filter (where a.decision = 'APPROVED') as approved
                                from training_approvals a where a.request_id = r.id) ac on true
            """;

    private static final String SELECT = "select r.id, r.request_code, e.id as e_id, e.full_name,"
            + " coalesce(e.email_klx, e.email, e.client_email) as e_email, bu.id as bu_id, bu.canonical_name,"
            + " e.manager_id, c.id as c_id, c.course_code, coalesce(r.title, c.title, ce.name) as subject_title,"
            + " ce.id as ce_id, r.request_date, r.cost_eur, r.currency, r.duration_hours, r.cost_centre, r.justification,"
            + " r.state, " + STAGE + " as current_stage, coalesce(ac.approved, 0) as approved, r.provenance,"
            + " r.created_at";

    private final JdbcTemplate jdbc;
    private final TrainingRequestRepository requests;
    private final TrainingApprovalRepository approvals;
    private final EmployeeRepository employees;
    private final CourseRepository courses;
    private final EmployeeAccessPolicy accessPolicy;
    private final EmployeeIdentityResolver identityResolver;
    private final ApproverDirectory approvers;
    private final NotificationService notifications;
    private final AuditTrail auditTrail;
    private final Clock clock;

    public TrainingRequestService(
            JdbcTemplate jdbc,
            TrainingRequestRepository requests,
            TrainingApprovalRepository approvals,
            EmployeeRepository employees,
            CourseRepository courses,
            EmployeeAccessPolicy accessPolicy,
            EmployeeIdentityResolver identityResolver,
            ApproverDirectory approvers,
            NotificationService notifications,
            AuditTrail auditTrail,
            Clock clock) {
        this.jdbc = jdbc;
        this.requests = requests;
        this.approvals = approvals;
        this.employees = employees;
        this.courses = courses;
        this.accessPolicy = accessPolicy;
        this.identityResolver = identityResolver;
        this.approvers = approvers;
        this.notifications = notifications;
        this.auditTrail = auditTrail;
        this.clock = clock;
    }

    /** Everything about the session needed to scope rows and decide eligibility. */
    record Actor(
            CurrentUser user, UUID employeeId, Optional<AppUser> appUser, boolean configuredManager, boolean central) {
        AppRole role() {
            return user.role();
        }
    }

    Actor actor(CurrentUser user) {
        UUID employeeId =
                identityResolver.findUnique(user.email()).map(Employee::getId).orElse(null);
        Optional<AppUser> appUser = approvers.appUser(user);
        boolean configuredManager = user.role() == AppRole.MANAGER && approvers.isConfigured(AppRole.MANAGER, appUser);
        boolean central = (user.role() == AppRole.TRAINING || user.role() == AppRole.FINANCE)
                && approvers.mayActForCentralStage(user.role(), appUser);
        return new Actor(user, employeeId, appUser, configuredManager, central);
    }

    private String scopeClause(Actor actor, List<Object> args) {
        return switch (actor.role()) {
            case TRAINING -> "true";
            case FINANCE -> "r.cost_eur > 0";
            case MANAGER -> {
                if (actor.employeeId() == null) {
                    yield actor.configuredManager() ? STAGE + " = 'MANAGER'" : "false";
                }
                args.add(actor.employeeId());
                args.add(actor.employeeId());
                yield "(e.id = ? or e.manager_id = ?"
                        + (actor.configuredManager() ? " or " + STAGE + " = 'MANAGER'" : "") + ")";
            }
            case EMPLOYEE -> {
                if (actor.employeeId() == null) {
                    yield "false";
                }
                args.add(actor.employeeId());
                yield "e.id = ?";
            }
        };
    }

    private String pendingMineClause(Actor actor, List<Object> args) {
        StringBuilder sql = new StringBuilder("(" + STAGE + " = ?");
        args.add(actor.role().name());
        if (actor.employeeId() != null) {
            sql.append(" and e.id <> ?");
            args.add(actor.employeeId());
        }
        switch (actor.role()) {
            case MANAGER -> {
                if (actor.configuredManager()) {
                    sql.append(" and true");
                } else if (actor.employeeId() != null) {
                    sql.append(" and e.manager_id = ?");
                    args.add(actor.employeeId());
                } else {
                    sql.append(" and false");
                }
            }
            case TRAINING, FINANCE -> sql.append(actor.central() ? " and true" : " and false");
            case EMPLOYEE -> sql.append(" and false");
        }
        return sql.append(")").toString();
    }

    @Transactional(readOnly = true)
    // S2077 reviewed: every user-supplied value is bound through a '?' JDBC parameter; only compile-time constant
    // SQL fragments (static column names, scope/filter clauses) are concatenated, never request input.
    @SuppressWarnings("java:S2077")
    public PageResponse<RequestDto> list(CurrentUser user, RequestFilter filter, int page, int size) {
        Actor actor = actor(user);
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where ").append(scopeClause(actor, args));
        if (filter.state() != null && !filter.state().isBlank()) {
            where.append(" and r.state = ?");
            args.add(filter.state().strip().toUpperCase(Locale.ROOT));
        }
        if (Boolean.TRUE.equals(filter.pendingMyApproval())) {
            where.append(" and ").append(pendingMineClause(actor, args));
        }
        if (filter.paid() != null) {
            where.append(filter.paid() ? " and r.cost_eur > 0" : " and r.cost_eur = 0");
        }
        if (filter.businessUnitId() != null) {
            where.append(" and e.primary_business_unit_id = ?");
            args.add(filter.businessUnitId());
        }
        if (filter.employeeId() != null) {
            // Applied on top of the role scope above, so a session can never widen what it may see.
            where.append(" and e.id = ?");
            args.add(filter.employeeId());
        }
        if (filter.search() != null && !filter.search().isBlank()) {
            String like = "%" + filter.search().strip().toLowerCase(Locale.ROOT) + "%";
            where.append(
                    " and (lower(r.request_code) like ? or lower(e.full_name) like ?"
                            + " or lower(coalesce(e.email_klx, e.email, '')) like ?"
                            + " or lower(coalesce(r.title, c.title, ce.name, '')) like ? or lower(coalesce(c.course_code, '')) like ?)");
            for (int i = 0; i < 5; i++) {
                args.add(like);
            }
        }
        Long total = jdbc.queryForObject("select count(*)" + FROM + where, Long.class, args.toArray());
        args.add(size);
        args.add((long) page * size);
        List<RequestDto> content = jdbc.query(
                SELECT + FROM + where + " order by r.request_date desc, r.request_code desc limit ? offset ?",
                (rs, i) -> row(rs, actor, null),
                args.toArray());
        long t = total == null ? 0 : total;
        return new PageResponse<>(content, page, size, t, (int) ((t + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public RequestDto get(CurrentUser user, UUID id) {
        return load(actor(user), id);
    }

    // S2077 reviewed: every user-supplied value is bound through a '?' JDBC parameter; only compile-time constant
    // SQL fragments (static column names, scope/filter clauses) are concatenated, never request input.
    @SuppressWarnings("java:S2077")
    private RequestDto load(Actor actor, UUID id) {
        List<Object> args = new ArrayList<>();
        String clause = scopeClause(actor, args);
        args.add(id);
        List<RequestDto> rows = jdbc.query(
                SELECT + FROM + " where " + clause + " and r.id = ?",
                (rs, i) -> row(rs, actor, decisions(rs.getObject("id", UUID.class))),
                args.toArray());
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("Training request", id);
        }
        return rows.getFirst();
    }

    private List<DecisionDto> decisions(UUID requestId) {
        return jdbc.query(
                """
                select a.id, a.approval_code, a.sequence_no, a.role_code, a.decision, a.decision_date, a.decided_at,
                       u.email, e.full_name, a.decision_comment, a.approver_user_id
                from training_approvals a
                left join app_users u on u.id = a.approver_user_id
                left join employees e on e.id = u.employee_id
                where a.request_id = ? order by a.sequence_no
                """,
                (rs, i) -> new DecisionDto(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        rs.getInt(3),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getObject(6, LocalDate.class),
                        instant(rs.getTimestamp(7)),
                        rs.getString(8),
                        rs.getString(9),
                        rs.getString(10),
                        rs.getObject(11) == null),
                requestId);
    }

    private RequestDto row(ResultSet rs, Actor actor, List<DecisionDto> decisions) throws SQLException {
        BigDecimal cost = rs.getBigDecimal("cost_eur");
        String stage = rs.getString("current_stage");
        UUID employeeId = rs.getObject("e_id", UUID.class);
        UUID managerId = rs.getObject("manager_id", UUID.class);
        UUID courseId = rs.getObject("c_id", UUID.class);
        UUID certId = rs.getObject("ce_id", UUID.class);
        return new RequestDto(
                rs.getObject("id", UUID.class),
                rs.getString("request_code"),
                new EmployeeRef(
                        employeeId,
                        rs.getString("full_name"),
                        rs.getString("e_email"),
                        rs.getObject("bu_id", UUID.class),
                        rs.getString("canonical_name")),
                courseId != null ? "COURSE" : certId != null ? "CERTIFICATION" : "TITLE",
                courseId,
                rs.getString("course_code"),
                rs.getString("subject_title"),
                certId,
                rs.getObject("request_date", LocalDate.class),
                cost,
                rs.getString("currency"),
                rs.getBigDecimal("duration_hours"),
                rs.getString("cost_centre"),
                rs.getString("justification"),
                ApprovalWorkflow.isPaid(cost),
                rs.getString("state"),
                stage,
                ApprovalWorkflow.requiredStages(cost).stream().map(Enum::name).toList(),
                rs.getInt("approved"),
                stage != null && canDecide(actor, AppRole.valueOf(stage), employeeId, managerId),
                rs.getString("provenance"),
                instant(rs.getTimestamp("created_at")),
                decisions);
    }

    static boolean canDecide(Actor actor, AppRole stage, UUID requesterId, UUID requesterManagerId) {
        if (stage != actor.role()
                || (actor.employeeId() != null && actor.employeeId().equals(requesterId))) {
            return false;
        }
        return switch (stage) {
            case MANAGER ->
                actor.configuredManager()
                        || (actor.employeeId() != null && actor.employeeId().equals(requesterManagerId));
            case TRAINING, FINANCE -> actor.central();
            case EMPLOYEE -> false;
        };
    }

    @Transactional
    public RequestDto submit(CurrentUser user, SubmitRequest body) {
        Actor actor = actor(user);
        Employee employee = targetEmployee(actor, body.employeeId());
        Course course = null;
        if (body.courseId() != null) {
            course = courses.findById(body.courseId())
                    .orElseThrow(() -> new ResourceNotFoundException("Course", body.courseId()));
            if (!course.isActive()) {
                throw new DomainException(
                        "course-inactive", HttpStatus.UNPROCESSABLE_CONTENT, "The course is no longer enrollable");
            }
        }
        String title = blankToNull(body.title());
        if (course == null && title == null) {
            throw new DomainException(
                    "subject-required", HttpStatus.BAD_REQUEST, "Select a catalogue course or enter a title");
        }
        BigDecimal cost = body.costEur() != null ? body.costEur() : course != null ? course.getCostEur() : null;
        if (cost == null || cost.signum() < 0) {
            throw new DomainException("cost-required", HttpStatus.BAD_REQUEST, "Cost in EUR (>= 0) is required");
        }
        BigDecimal duration =
                body.durationHours() != null ? body.durationHours() : course != null ? course.getDurationHours() : null;
        TrainingRequest r =
                create(employee, course, null, title, cost, duration, body.costCentre(), body.justification());
        afterSubmit(actor, r);
        return load(actor, r.getId());
    }

    /** Paid certifications follow the standard sequential approval workflow (section 2.8). */
    @Transactional
    public TrainingRequest submitForCertification(CurrentUser user, Certification certification, String justification) {
        Actor actor = actor(user);
        TrainingRequest r = create(
                certification.getEmployee(),
                null,
                certification,
                certification.getName(),
                certification.getCostEur(),
                null,
                null,
                justification == null || justification.isBlank()
                        ? "Certification fee for " + certification.getName()
                        : justification);
        afterSubmit(actor, r);
        return r;
    }

    private TrainingRequest create(
            Employee employee,
            Course course,
            Certification certification,
            String title,
            BigDecimal cost,
            BigDecimal duration,
            String costCentre,
            String justification) {
        TrainingRequest r = new TrainingRequest();
        r.setRequestCode(newCode());
        r.setEmployee(employee);
        r.setCourse(course);
        r.setCertification(certification);
        r.setTitle(title);
        r.setRequestDate(LocalDate.now(clock));
        r.setCostEur(cost.setScale(2, RoundingMode.HALF_UP));
        r.setCurrency("EUR");
        r.setDurationHours(duration);
        r.setCostCentre(blankToNull(costCentre));
        r.setJustification(justification.strip());
        r.setState(RequestState.PENDING);
        r.setProvenance("Application submission");
        return requests.saveAndFlush(r);
    }

    private void afterSubmit(Actor actor, TrainingRequest r) {
        Map<String, Object> after = new HashMap<>();
        after.put("requestCode", r.getRequestCode());
        after.put("employeeId", r.getEmployee().getId().toString());
        after.put("costEur", r.getCostEur());
        after.put("state", r.getState().name());
        after.put("requiredStages", ApprovalWorkflow.requiredStages(r.getCostEur()));
        auditTrail.record(new AuditRecord(
                "TRAINING_REQUEST_SUBMITTED",
                "TrainingRequest",
                r.getId().toString(),
                actor.role().name(),
                null,
                after,
                null,
                null,
                "Request " + r.getRequestCode() + " submitted"));
        notifyStage(r, AppRole.MANAGER, 1);
    }

    @Transactional
    public RequestDto decide(CurrentUser user, UUID id, DecisionRequest body) {
        Actor actor = actor(user);
        if (actor.role() == AppRole.EMPLOYEE) {
            throw new DomainException("not-an-approver", HttpStatus.FORBIDDEN, "Employees cannot approve requests");
        }
        jdbc.queryForList("select id from training_requests where id = ? for update", id);
        RequestDto visible = load(actor, id);
        TrainingRequest r =
                requests.findById(id).orElseThrow(() -> new ResourceNotFoundException("Training request", id));
        List<TrainingApproval> history = approvals.findByRequestIdOrderBySequenceNo(id);
        List<ApprovalWorkflow.Step> steps = history.stream()
                .map(a -> new ApprovalWorkflow.Step(a.getSequenceNo(), a.getRoleCode(), a.getDecision()))
                .toList();
        int sequence = ApprovalWorkflow.nextSequence(r.getCostEur(), steps, actor.role());
        UUID managerId = r.getEmployee().getManager() == null
                ? null
                : r.getEmployee().getManager().getId();
        if (!canDecide(actor, actor.role(), r.getEmployee().getId(), managerId)) {
            throw new DomainException(
                    "not-authorized-approver",
                    HttpStatus.FORBIDDEN,
                    "You are not an authorized " + actor.role() + " approver for request " + visible.requestCode());
        }
        RequestState before = r.getState();
        Instant now = Instant.now(clock);
        TrainingApproval a = new TrainingApproval();
        String code = "AP-" + r.getRequestCode() + "-" + sequence;
        a.setApprovalCode(code.length() > 32 ? code.substring(code.length() - 32) : code);
        a.setRequest(r);
        a.setSequenceNo(sequence);
        a.setRoleCode(actor.role());
        a.setDecision(body.decision());
        a.setDecisionDate(LocalDate.now(clock));
        a.setDecidedAt(now);
        a.setApprover(actor.appUser().orElse(null));
        a.setComment(blankToNull(body.comment()));
        a.setProvenance("Application decision");
        approvals.saveAndFlush(a);
        List<ApprovalWorkflow.Step> updated = new ArrayList<>(steps);
        updated.add(new ApprovalWorkflow.Step(sequence, actor.role(), body.decision()));
        RequestState state = ApprovalWorkflow.derive(r.getCostEur(), updated);
        r.setState(state);
        requests.saveAndFlush(r);

        Map<String, Object> beforeState = new HashMap<>();
        beforeState.put("state", before.name());
        Map<String, Object> after = new HashMap<>();
        after.put("state", state.name());
        after.put("sequenceNo", sequence);
        after.put("role", actor.role().name());
        after.put("decision", body.decision().name());
        after.put("approver", user.email());
        after.put("comment", a.getComment());
        auditTrail.record(new AuditRecord(
                "TRAINING_REQUEST_DECISION",
                "TrainingRequest",
                r.getId().toString(),
                actor.role().name(),
                beforeState,
                after,
                null,
                null,
                actor.role() + " " + body.decision() + " request " + r.getRequestCode()));

        String subject = subject(r);
        if (state == RequestState.REJECTED) {
            notifications.notify(new NewNotification(
                    r.getEmployee().getId(),
                    null,
                    NotificationType.REJECTED,
                    "Request " + r.getRequestCode() + " rejected",
                    actor.role() + " rejected your request for " + subject
                            + (a.getComment() == null ? "" : ": " + a.getComment()),
                    "TrainingRequest",
                    r.getId().toString(),
                    "REQ:" + r.getId() + ":REJECTED"));
        } else if (state == RequestState.APPROVED) {
            notifications.notify(new NewNotification(
                    r.getEmployee().getId(),
                    null,
                    NotificationType.APPROVED,
                    "Request " + r.getRequestCode() + " approved",
                    "Every required stage approved your request for " + subject,
                    "TrainingRequest",
                    r.getId().toString(),
                    "REQ:" + r.getId() + ":APPROVED"));
        } else {
            notifyStage(r, ApprovalWorkflow.currentStage(r.getCostEur(), updated), sequence + 1);
        }
        return load(actor, id);
    }

    private void notifyStage(TrainingRequest r, AppRole stage, int sequence) {
        UUID managerId = r.getEmployee().getManager() == null
                ? null
                : r.getEmployee().getManager().getId();
        Set<UUID> recipients = approvers.stageRecipients(stage, managerId);
        recipients.remove(r.getEmployee().getId());
        for (UUID recipient : recipients) {
            notifications.notify(new NewNotification(
                    recipient,
                    stage,
                    NotificationType.APPROVAL_PENDING,
                    "Approval needed: " + r.getRequestCode(),
                    r.getEmployee().getFullName() + " requests " + subject(r) + " (" + r.getCostEur() + " EUR). Stage "
                            + sequence + ": " + stage + ".",
                    "TrainingRequest",
                    r.getId().toString(),
                    "REQ:" + r.getId() + ":STAGE:" + sequence + ":" + recipient));
        }
    }

    private Employee targetEmployee(Actor actor, UUID employeeId) {
        if (employeeId == null || employeeId.equals(actor.employeeId())) {
            if (actor.employeeId() == null) {
                throw new DomainException(
                        "no-linked-employee",
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "Your account is not linked to an employee record");
            }
            return employees.findById(actor.employeeId()).orElseThrow();
        }
        if (actor.role() != AppRole.MANAGER && actor.role() != AppRole.TRAINING) {
            throw new DomainException("not-allowed", HttpStatus.FORBIDDEN, "You can only submit requests for yourself");
        }
        Employee target =
                employees.findById(employeeId).orElseThrow(() -> new ResourceNotFoundException("Employee", employeeId));
        EmployeeScope scope = accessPolicy.scopeFor(actor.user());
        if (!EmployeeAccessPolicy.allows(scope, target)) {
            throw new ResourceNotFoundException("Employee", employeeId);
        }
        return target;
    }

    private static String subject(TrainingRequest r) {
        if (r.getCourse() != null) {
            return r.getCourse().getTitle();
        }
        if (r.getCertification() != null) {
            return r.getCertification().getName();
        }
        return r.getTitle();
    }

    private static String newCode() {
        byte[] bytes = new byte[3];
        ThreadLocalRandom.current().nextBytes(bytes);
        return "REQ-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + "-"
                + HexFormat.of().withUpperCase().formatHex(bytes);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static Instant instant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }
}
