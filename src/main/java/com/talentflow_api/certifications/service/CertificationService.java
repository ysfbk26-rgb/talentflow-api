package com.talentflow_api.certifications.service;

import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.certifications.domain.Certification;
import com.talentflow_api.certifications.domain.CertificationValidationState;
import com.talentflow_api.certifications.repository.CertificationRepository;
import com.talentflow_api.certifications.service.CertificationDtos.CertificationDto;
import com.talentflow_api.certifications.service.CertificationDtos.CertificationFilter;
import com.talentflow_api.certifications.service.CertificationDtos.CertificationRef;
import com.talentflow_api.certifications.service.CertificationDtos.EmployeeRef;
import com.talentflow_api.certifications.service.CertificationDtos.RejectCertification;
import com.talentflow_api.certifications.service.CertificationDtos.SubmitCertification;
import com.talentflow_api.common.audit.AuditRecord;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.common.web.PageResponse;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.notifications.service.NotificationService;
import com.talentflow_api.notifications.service.NotificationService.NewNotification;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.repository.EmployeeRepository;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import com.talentflow_api.organization.service.EmployeeScope;
import com.talentflow_api.requests.domain.NotificationType;
import com.talentflow_api.requests.service.TrainingRequestService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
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

/** Certification registration, renewal links and Training validation (section 2.8). */
@Service
public class CertificationService {

    private static final String FROM = """
             from certifications ce
             join employees e on e.id = ce.employee_id
             left join business_units bu on bu.id = e.primary_business_unit_id
             left join app_users vu on vu.id = ce.validated_by_user_id
             left join certifications rp on rp.id = ce.replaces_certification_id
             left join lateral (select tr.id, tr.state from training_requests tr where tr.certification_id = ce.id
                                order by tr.created_at desc limit 1) lr on true
            """;
    private static final String SELECT = "select ce.id, ce.certification_code, e.id as e_id, e.full_name,"
            + " coalesce(e.email_klx, e.email, e.client_email) as e_email, bu.id as bu_id, bu.canonical_name,"
            + " ce.name, ce.issuer, ce.obtained_date, ce.expiry_date, ce.role_relevant, ce.validation_state,"
            + " ce.validated_at, vu.email as v_email, ce.rejection_reason, ce.evidence_reference, ce.cost_eur,"
            + " ce.currency, rp.id as rp_id, rp.certification_code as rp_code, rp.name as rp_name,"
            + " rp.validation_state as rp_state, lr.id as lr_id, lr.state as lr_state, ce.provenance, ce.created_at,"
            + " exists (select 1 from certifications rn where rn.replaces_certification_id = ce.id"
            + " and rn.validation_state = 'VALIDATED' and rn.role_relevant and (rn.validated_at is null"
            + " or cast(rn.validated_at at time zone 'UTC' as date) <= ?)) as superseded";

    private final JdbcTemplate jdbc;
    private final CertificationRepository certifications;
    private final EmployeeRepository employees;
    private final AppUserRepository users;
    private final EmployeeAccessPolicy accessPolicy;
    private final EmployeeIdentityResolver identityResolver;
    private final BusinessParameterService parameters;
    private final NotificationService notifications;
    private final TrainingRequestService requests;
    private final AuditTrail auditTrail;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public CertificationService(
            JdbcTemplate jdbc,
            CertificationRepository certifications,
            EmployeeRepository employees,
            AppUserRepository users,
            EmployeeAccessPolicy accessPolicy,
            EmployeeIdentityResolver identityResolver,
            BusinessParameterService parameters,
            NotificationService notifications,
            TrainingRequestService requests,
            AuditTrail auditTrail,
            ApplicationEventPublisher events,
            Clock clock) {
        this.jdbc = jdbc;
        this.certifications = certifications;
        this.employees = employees;
        this.users = users;
        this.accessPolicy = accessPolicy;
        this.identityResolver = identityResolver;
        this.parameters = parameters;
        this.notifications = notifications;
        this.requests = requests;
        this.auditTrail = auditTrail;
        this.events = events;
        this.clock = clock;
    }

    private static String scope(EmployeeScope scope, List<Object> args) {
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

    @Transactional(readOnly = true)
    // S2077 reviewed: every user-supplied value is bound through a '?' JDBC parameter; only compile-time constant
    // SQL fragments (static column names, scope/filter clauses) are concatenated, never request input.
    @SuppressWarnings("java:S2077")
    public PageResponse<CertificationDto> list(CurrentUser user, CertificationFilter filter, int page, int size) {
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where ").append(scope(accessPolicy.scopeFor(user), args));
        if (filter.validationState() != null && !filter.validationState().isBlank()) {
            where.append(" and ce.validation_state = ?");
            args.add(filter.validationState().strip().toUpperCase(Locale.ROOT));
        }
        if (filter.roleRelevant() != null) {
            where.append(" and ce.role_relevant = ?");
            args.add(filter.roleRelevant());
        }
        if (filter.employeeId() != null) {
            where.append(" and e.id = ?");
            args.add(filter.employeeId());
        }
        if (filter.search() != null && !filter.search().isBlank()) {
            String like = "%" + filter.search().strip().toLowerCase(Locale.ROOT) + "%";
            where.append(" and (lower(ce.certification_code) like ? or lower(ce.name) like ? or lower(ce.issuer) like ?"
                    + " or lower(e.full_name) like ? or lower(coalesce(e.email_klx, e.email, '')) like ?)");
            for (int i = 0; i < 5; i++) {
                args.add(like);
            }
        }
        Long total = jdbc.queryForObject("select count(*)" + FROM + where, Long.class, args.toArray());
        LocalDate ref = parameters.referenceDate();
        int window = parameters.complianceParameters().certificationWindowDays();
        List<Object> pageArgs = new ArrayList<>();
        pageArgs.add(java.sql.Date.valueOf(ref));
        pageArgs.addAll(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<CertificationDto> content = jdbc.query(
                SELECT + FROM + where
                        + " order by case ce.validation_state when 'PENDING' then 0 else 1 end, ce.expiry_date, ce.id"
                        + " limit ? offset ?",
                (rs, i) -> row(rs, ref, window, null),
                pageArgs.toArray());
        long t = total == null ? 0 : total;
        return new PageResponse<>(content, page, size, t, (int) ((t + size - 1) / size));
    }

    @Transactional(readOnly = true)
    // S2077 reviewed: every user-supplied value is bound through a '?' JDBC parameter; only compile-time constant
    // SQL fragments (static column names, scope/filter clauses) are concatenated, never request input.
    @SuppressWarnings("java:S2077")
    public CertificationDto get(CurrentUser user, UUID id) {
        List<Object> args = new ArrayList<>();
        LocalDate ref = parameters.referenceDate();
        args.add(java.sql.Date.valueOf(ref));
        String clause = scope(accessPolicy.scopeFor(user), args);
        args.add(id);
        int window = parameters.complianceParameters().certificationWindowDays();
        List<CertificationDto> rows = jdbc.query(
                SELECT + FROM + " where " + clause + " and ce.id = ?",
                (rs, i) -> row(rs, ref, window, renewals(id)),
                args.toArray());
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("Certification", id);
        }
        return rows.getFirst();
    }

    private List<CertificationRef> renewals(UUID id) {
        return jdbc.query(
                "select id, certification_code, name, validation_state from certifications"
                        + " where replaces_certification_id = ? order by created_at",
                (rs, i) -> new CertificationRef(
                        rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)),
                id);
    }

    private static CertificationDto row(ResultSet rs, LocalDate ref, int window, List<CertificationRef> renewals)
            throws SQLException {
        LocalDate expiry = rs.getObject("expiry_date", LocalDate.class);
        String state = rs.getString("validation_state");
        boolean relevant = rs.getBoolean("role_relevant");
        Timestamp validatedAt = rs.getTimestamp("validated_at");
        boolean validatedByRef = validatedAt == null
                || !validatedAt.toInstant().atZone(ZoneOffset.UTC).toLocalDate().isAfter(ref);
        boolean counts = "VALIDATED".equals(state) && relevant && validatedByRef && !rs.getBoolean("superseded");
        String expiryStatus =
                expiry.isBefore(ref) ? "EXPIRED" : !expiry.minusDays(window).isAfter(ref) ? "EXPIRING" : "VALID";
        UUID rpId = rs.getObject("rp_id", UUID.class);
        return new CertificationDto(
                rs.getObject("id", UUID.class),
                rs.getString("certification_code"),
                new EmployeeRef(
                        rs.getObject("e_id", UUID.class),
                        rs.getString("full_name"),
                        rs.getString("e_email"),
                        rs.getObject("bu_id", UUID.class),
                        rs.getString("canonical_name")),
                rs.getString("name"),
                rs.getString("issuer"),
                rs.getObject("obtained_date", LocalDate.class),
                expiry,
                relevant,
                state,
                validatedAt == null ? null : validatedAt.toInstant(),
                rs.getString("v_email"),
                rs.getString("rejection_reason"),
                rs.getString("evidence_reference"),
                rs.getBigDecimal("cost_eur"),
                rs.getString("currency"),
                rpId == null
                        ? null
                        : new CertificationRef(
                                rpId, rs.getString("rp_code"), rs.getString("rp_name"), rs.getString("rp_state")),
                renewals,
                expiryStatus,
                counts,
                rs.getObject("lr_id", UUID.class),
                rs.getString("lr_state"),
                rs.getString("provenance"),
                rs.getTimestamp("created_at").toInstant());
    }

    @Transactional
    public CertificationDto submit(CurrentUser user, SubmitCertification body) {
        Employee employee = target(user, body.employeeId());
        if (body.expiryDate().isBefore(body.obtainedDate())) {
            throw new DomainException(
                    "invalid-dates", HttpStatus.BAD_REQUEST, "The expiry date cannot be before the obtained date");
        }
        Certification replaces = null;
        if (body.replacesCertificationId() != null) {
            replaces = certifications
                    .findById(body.replacesCertificationId())
                    .orElseThrow(() -> new ResourceNotFoundException("Certification", body.replacesCertificationId()));
            if (!replaces.getEmployee().getId().equals(employee.getId())) {
                throw new DomainException(
                        "renewal-other-employee",
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "A renewal must replace a certification of the same employee");
            }
        }
        BigDecimal cost = (body.costEur() == null ? BigDecimal.ZERO : body.costEur()).setScale(2, RoundingMode.HALF_UP);
        Certification c = new Certification();
        byte[] bytes = new byte[4];
        ThreadLocalRandom.current().nextBytes(bytes);
        c.setCertificationCode("CERT-" + HexFormat.of().withUpperCase().formatHex(bytes));
        c.setEmployee(employee);
        c.setName(body.name().strip());
        c.setIssuer(body.issuer().strip());
        c.setObtainedDate(body.obtainedDate());
        c.setExpiryDate(body.expiryDate());
        c.setRoleRelevant(body.roleRelevant());
        c.setValidationState(CertificationValidationState.PENDING);
        c.setEvidenceReference(body.evidenceReference().strip());
        c.setCostEur(cost);
        c.setCurrency("EUR");
        c.setReplaces(replaces);
        c.setProvenance("Application registration");
        certifications.saveAndFlush(c);
        Map<String, Object> after = new HashMap<>();
        after.put("certificationCode", c.getCertificationCode());
        after.put("employeeId", employee.getId().toString());
        after.put("validationState", "PENDING");
        after.put("replaces", replaces == null ? null : replaces.getCertificationCode());
        auditTrail.record(new AuditRecord(
                "CERTIFICATION_SUBMITTED",
                "Certification",
                c.getId().toString(),
                user.role().name(),
                null,
                after,
                null,
                null,
                (replaces == null ? "Certification " : "Renewal ") + c.getCertificationCode() + " registered"));
        if (cost.signum() > 0) {
            requests.submitForCertification(user, c, body.justification());
        }
        return get(user, c.getId());
    }

    @Transactional
    public CertificationDto validate(CurrentUser user, UUID id) {
        return decide(user, id, CertificationValidationState.VALIDATED, null);
    }

    @Transactional
    public CertificationDto reject(CurrentUser user, UUID id, RejectCertification body) {
        return decide(user, id, CertificationValidationState.REJECTED, body == null ? null : body.reason());
    }

    private CertificationDto decide(CurrentUser user, UUID id, CertificationValidationState target, String reason) {
        if (user.role() != AppRole.TRAINING) {
            throw new DomainException("not-allowed", HttpStatus.FORBIDDEN, "Only Training validates certifications");
        }
        Certification c =
                certifications.findById(id).orElseThrow(() -> new ResourceNotFoundException("Certification", id));
        if (c.getValidationState() != CertificationValidationState.PENDING) {
            throw new DomainException(
                    "certification-already-decided",
                    HttpStatus.CONFLICT,
                    "Certification " + c.getCertificationCode() + " is already " + c.getValidationState());
        }
        c.setValidationState(target);
        if (target == CertificationValidationState.VALIDATED) {
            c.setValidatedAt(Instant.now(clock));
            users.findById(user.id())
                    .or(() -> users.findByEmailIgnoreCase(user.email()))
                    .ifPresent(c::setValidatedBy);
            c.setRejectionReason(null);
        } else {
            c.setRejectionReason(reason == null || reason.isBlank() ? null : reason.strip());
        }
        certifications.saveAndFlush(c);
        Map<String, Object> before = new HashMap<>();
        before.put("validationState", "PENDING");
        Map<String, Object> after = new HashMap<>();
        after.put("validationState", target.name());
        after.put("reason", c.getRejectionReason());
        auditTrail.record(new AuditRecord(
                target == CertificationValidationState.VALIDATED ? "CERTIFICATION_VALIDATED" : "CERTIFICATION_REJECTED",
                "Certification",
                c.getId().toString(),
                user.role().name(),
                before,
                after,
                null,
                null,
                "Certification " + c.getCertificationCode() + " " + target));
        boolean validated = target == CertificationValidationState.VALIDATED;
        notifications.notify(new NewNotification(
                c.getEmployee().getId(),
                null,
                validated ? NotificationType.APPROVED : NotificationType.REJECTED,
                "Certification " + (validated ? "validated" : "rejected") + ": " + c.getName(),
                validated
                        ? "Training validated " + c.getName() + " (expires " + c.getExpiryDate() + ")."
                        : "Training rejected " + c.getName()
                                + (c.getRejectionReason() == null ? "." : ": " + c.getRejectionReason()),
                "Certification",
                c.getId().toString(),
                "CERT:" + c.getId() + ":" + target.name()));
        events.publishEvent(new CertificationDecidedEvent(c.getId(), target.name()));
        return get(user, id);
    }

    private Employee target(CurrentUser user, UUID employeeId) {
        Employee self = identityResolver.findUnique(user.email()).orElse(null);
        if (employeeId == null || (self != null && self.getId().equals(employeeId))) {
            if (self == null) {
                throw new DomainException(
                        "no-linked-employee",
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "Your account is not linked to an employee record");
            }
            return self;
        }
        if (user.role() != AppRole.MANAGER && user.role() != AppRole.TRAINING) {
            throw new DomainException(
                    "not-allowed", HttpStatus.FORBIDDEN, "You can only register your own certifications");
        }
        Employee target =
                employees.findById(employeeId).orElseThrow(() -> new ResourceNotFoundException("Employee", employeeId));
        if (!EmployeeAccessPolicy.allows(accessPolicy.scopeFor(user), target)) {
            throw new ResourceNotFoundException("Employee", employeeId);
        }
        return target;
    }
}
