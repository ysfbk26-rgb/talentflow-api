package com.talentflow_api.compliance.service;

import com.talentflow_api.common.audit.AuditRecord;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.compliance.domain.ComplianceStatus;
import com.talentflow_api.compliance.domain.EmployeeComplianceState;
import com.talentflow_api.compliance.domain.TrainingStatus;
import com.talentflow_api.compliance.service.ComplianceRules.Evidence;
import com.talentflow_api.compliance.service.ComplianceRules.EvidenceSummary;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.config.service.BusinessParameterService.ComplianceParameters;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deterministic compliance calculation (section 3.6). Builds PIFOR, mandatory-assignment and certification obligations
 * for every active employee at the configured reference date, evaluates them against all historical completion
 * evidence and persists the obligation and employee roll-up results idempotently (upsert + stale removal).
 */
@Service
public class ComplianceEngineService {

    private static final Logger log = LoggerFactory.getLogger(ComplianceEngineService.class);
    private static final long LOCK_KEY = 3_000_001L;

    public static final String SOURCE_PIFOR = "PIFOR";
    public static final String SOURCE_ASSIGNMENT = "MANDATORY_ASSIGNMENT";
    public static final String SOURCE_CERTIFICATION = "CERTIFICATION";

    public record RecomputeResult(
            LocalDate referenceDate,
            int activeEmployees,
            int obligations,
            Map<String, Integer> obligationsBySource,
            Map<ComplianceStatus, Integer> obligationsByStatus,
            Map<EmployeeComplianceState, Integer> employeesByState,
            int diagnostics,
            Instant calculatedAt,
            long durationMs) {}

    record EmployeeRow(
            UUID id,
            String employeeType,
            String role,
            LocalDate entry,
            LocalDate internalization,
            LocalDate leave,
            boolean active,
            String buName,
            Boolean buSupported) {}

    record CourseRow(UUID id, BigDecimal duration, String provider, String contentId) {}

    record ActivityRow(
            UUID employeeId,
            UUID courseId,
            String provider,
            String contentId,
            Evidence evidence,
            LocalDate registrationEnd) {}

    record MappingRow(String piforCode, UUID courseId, String courseCode, int deadlineDays) {}

    record CertRow(
            UUID id,
            UUID employeeId,
            LocalDate expiry,
            boolean relevant,
            String state,
            Instant validatedAt,
            UUID replaces) {}

    static final class Draft {
        final UUID courseId;
        final TreeSet<String> sources = new TreeSet<>();
        final TreeSet<String> piforCodes = new TreeSet<>();
        LocalDate targetDate;
        String targetGroup;

        Draft(UUID courseId) {
            this.courseId = courseId;
        }

        void offerTarget(LocalDate date) {
            if (date != null && (targetDate == null || date.isBefore(targetDate))) {
                targetDate = date;
            }
        }
    }

    private final JdbcTemplate jdbc;
    private final BusinessParameterService parameters;
    private final AuditTrail auditTrail;

    public ComplianceEngineService(JdbcTemplate jdbc, BusinessParameterService parameters, AuditTrail auditTrail) {
        this.jdbc = jdbc;
        this.parameters = parameters;
        this.auditTrail = auditTrail;
    }

    /** Recomputes when nothing has been calculated yet or the stored reference date differs from the parameter. */
    @Transactional
    public void ensureCurrent() {
        LocalDate reference = parameters.referenceDate();
        Long stale = jdbc.queryForObject(
                "select count(*) from employee_compliance_statuses where reference_date <> ?",
                Long.class,
                Date.valueOf(reference));
        Long total = jdbc.queryForObject("select count(*) from employee_compliance_statuses", Long.class);
        Long employees = jdbc.queryForObject("select count(*) from employees", Long.class);
        if ((total == 0 && employees > 0) || stale > 0) {
            recompute(null);
        }
    }

    @Transactional
    public RecomputeResult recompute(String actorRole) {
        long started = System.currentTimeMillis();
        jdbc.queryForList("select pg_advisory_xact_lock(?)", LOCK_KEY);
        ComplianceParameters p = parameters.complianceParameters();
        LocalDate ref = p.referenceDate();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Timestamp nowTs = Timestamp.from(now);

        List<EmployeeRow> employees = jdbc.query(
                """
                select e.id, e.employee_type, e.hr_role, e.entry_date, e.internalization_date, e.leave_date, e.active,
                       bu.canonical_name, bu.supported
                from employees e left join business_units bu on bu.id = e.primary_business_unit_id
                """,
                (rs, i) -> new EmployeeRow(
                        rs.getObject("id", UUID.class),
                        rs.getString("employee_type"),
                        rs.getString("hr_role"),
                        rs.getObject("entry_date", LocalDate.class),
                        rs.getObject("internalization_date", LocalDate.class),
                        rs.getObject("leave_date", LocalDate.class),
                        rs.getBoolean("active"),
                        rs.getString("canonical_name"),
                        (Boolean) rs.getObject("supported")));
        PiforRuleMatcher matcher = new PiforRuleMatcher(loadRules(jdbc));
        Map<String, List<MappingRow>> mappings = new HashMap<>();
        jdbc.query("""
                select pc.code, coalesce(m.course_id, c.id) as course_id, m.course_code, m.initial_deadline_days
                from pifor_course_mappings m
                join pifor_codes pc on pc.id = m.pifor_code_id
                left join courses c on c.course_code = m.course_code
                """, rs -> {
            mappings.computeIfAbsent(rs.getString(1), k -> new ArrayList<>())
                    .add(new MappingRow(rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getInt(4)));
        });
        Map<UUID, CourseRow> courses = new HashMap<>();
        jdbc.query(
                "select c.id, c.duration_hours, p.code, c.provider_content_id from courses c join learning_providers p on p.id = c.provider_id",
                rs -> {
                    UUID id = rs.getObject(1, UUID.class);
                    courses.put(id, new CourseRow(id, rs.getBigDecimal(2), rs.getString(3), rs.getString(4)));
                });
        Map<UUID, List<ActivityRow>> activities = loadEvidence(jdbc, null);
        Map<UUID, List<Object[]>> assignments = new HashMap<>();
        jdbc.query(
                "select employee_id, course_id, target_date from training_assignments where assignment_type = 'MANDATORY'",
                rs -> {
                    assignments
                            .computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>())
                            .add(new Object[] {rs.getObject(2, UUID.class), rs.getObject(3, LocalDate.class)});
                });
        List<CertRow> certs = jdbc.query(
                "select id, employee_id, expiry_date, role_relevant, validation_state, validated_at, replaces_certification_id from certifications",
                (rs, i) -> new CertRow(
                        rs.getObject(1, UUID.class),
                        rs.getObject(2, UUID.class),
                        rs.getObject(3, LocalDate.class),
                        rs.getBoolean(4),
                        rs.getString(5),
                        rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant(),
                        rs.getObject(7, UUID.class)));
        Map<UUID, List<CertRow>> certsByEmployee = new HashMap<>();
        for (CertRow cert : certs) {
            certsByEmployee
                    .computeIfAbsent(cert.employeeId(), k -> new ArrayList<>())
                    .add(cert);
        }

        List<Object[]> trainingRows = new ArrayList<>();
        List<Object[]> certRows = new ArrayList<>();
        List<Object[]> statusRows = new ArrayList<>();
        Map<String, Integer> bySource = new LinkedHashMap<>();
        Map<ComplianceStatus, Integer> byStatus = new EnumMap<>(ComplianceStatus.class);
        Map<EmployeeComplianceState, Integer> byState = new EnumMap<>(EmployeeComplianceState.class);
        int active = 0;
        int diagnostics = 0;

        for (EmployeeRow e : employees) {
            if (!ComplianceRules.activeOn(e.active(), e.entry(), e.leave(), ref)) {
                continue;
            }
            active++;
            List<String> notes = new ArrayList<>();
            boolean eligible = e.buName() != null && Boolean.TRUE.equals(e.buSupported());
            Map<UUID, Draft> drafts = new LinkedHashMap<>();
            String targetGroup = null;
            Integer rulePriority = null;
            List<ActivityRow> evidence = activities.getOrDefault(e.id(), List.of());
            if (!eligible) {
                notes.add(
                        e.buName() == null
                                ? "PRIMARY_BU_MISSING: PIFOR eligibility cannot be established"
                                : "PRIMARY_BU_UNSUPPORTED: " + e.buName() + " has no IFCAM structure");
            } else {
                String category = "EXTERNAL".equals(e.employeeType()) ? "KLx_Ext" : "KLx_Int";
                Optional<PiforRuleMatcher.Rule> rule = matcher.match(category, e.buName(), e.role());
                if (rule.isEmpty()) {
                    notes.add("NO_PIFOR_RULE: no applicability rule matched");
                } else {
                    targetGroup = rule.get().targetGroup();
                    rulePriority = rule.get().priority();
                    LocalDate base = e.internalization() != null ? e.internalization() : e.entry();
                    for (String code : rule.get().normalizedCodes()) {
                        List<MappingRow> mapped = mappings.get(code);
                        if (mapped == null || mapped.isEmpty()) {
                            notes.add("PIFOR_UNMAPPED: " + code);
                            continue;
                        }
                        for (MappingRow m : mapped) {
                            if (m.courseId() == null) {
                                notes.add("PIFOR_COURSE_MISSING: " + code + " -> " + m.courseCode());
                                continue;
                            }
                            Draft d = drafts.computeIfAbsent(m.courseId(), Draft::new);
                            d.sources.add(SOURCE_PIFOR);
                            d.piforCodes.add(code);
                            d.targetGroup = targetGroup;
                            CourseRow course = courses.get(m.courseId());
                            LocalDate registrationEnd = evidence.stream()
                                    .filter(a -> "IFCAM".equals(a.provider()) && matches(a, course))
                                    .map(ActivityRow::registrationEnd)
                                    .filter(java.util.Objects::nonNull)
                                    .min(LocalDate::compareTo)
                                    .orElse(null);
                            int days = m.deadlineDays() > 0 ? m.deadlineDays() : p.piforInitialDeadlineDays();
                            d.offerTarget(
                                    registrationEnd != null
                                            ? registrationEnd
                                            : base == null ? null : base.plusDays(days));
                        }
                    }
                }
            }
            for (Object[] a : assignments.getOrDefault(e.id(), List.of())) {
                Draft d = drafts.computeIfAbsent((UUID) a[0], Draft::new);
                d.sources.add(SOURCE_ASSIGNMENT);
                d.offerTarget((LocalDate) a[1]);
            }

            List<ComplianceStatus> statuses = new ArrayList<>();
            for (Draft d : drafts.values()) {
                CourseRow course = courses.get(d.courseId);
                List<Evidence> matched = new ArrayList<>();
                for (ActivityRow a : evidence) {
                    if (matches(a, course)) {
                        matched.add(a.evidence());
                    }
                }
                EvidenceSummary s = ComplianceRules.summarize(matched, ref);
                int window = ComplianceRules.trainingWindow(
                        course == null ? null : course.duration(),
                        p.shortMaxHours(),
                        p.shortWindowDays(),
                        p.longWindowDays());
                TrainingStatus ts = ComplianceRules.trainingStatus(s.completed(), d.targetDate, s.progress(), ref);
                ComplianceStatus cs = ComplianceRules.deadlineCompliance(s.completed(), d.targetDate, window, ref);
                Boolean late = s.completed() && s.completionDate() != null && d.targetDate != null
                        ? s.completionDate().isAfter(d.targetDate)
                        : null;
                statuses.add(cs);
                byStatus.merge(cs, 1, Integer::sum);
                d.sources.forEach(src -> bySource.merge(src, 1, Integer::sum));
                trainingRows.add(new Object[] {
                    e.id(),
                    d.courseId,
                    d.piforCodes.isEmpty() ? null : String.join("|", d.piforCodes),
                    d.targetDate == null ? null : Date.valueOf(d.targetDate),
                    cs.name(),
                    ts.name(),
                    late,
                    Date.valueOf(ref),
                    nowTs,
                    String.join(",", d.sources),
                    s.progress(),
                    s.completionDate() == null ? null : Date.valueOf(s.completionDate()),
                    window,
                    d.targetGroup
                });
            }

            for (CertRow cert : certsByEmployee.getOrDefault(e.id(), List.of())) {
                if (!countsAsCertificationObligation(cert, certs, ref)) {
                    continue;
                }
                ComplianceStatus cs =
                        ComplianceRules.deadlineCompliance(false, cert.expiry(), p.certificationWindowDays(), ref);
                statuses.add(cs);
                byStatus.merge(cs, 1, Integer::sum);
                bySource.merge(SOURCE_CERTIFICATION, 1, Integer::sum);
                certRows.add(new Object[] {
                    e.id(),
                    cert.id(),
                    Date.valueOf(cert.expiry()),
                    cs.name(),
                    Date.valueOf(ref),
                    nowTs,
                    SOURCE_CERTIFICATION,
                    p.certificationWindowDays()
                });
            }

            EmployeeComplianceState state = ComplianceRules.rollUp(eligible, statuses);
            byState.merge(state, 1, Integer::sum);
            if (!notes.isEmpty()) {
                diagnostics++;
            }
            String diagnostic = notes.isEmpty() ? null : String.join("; ", notes);
            if (diagnostic != null && diagnostic.length() > 500) {
                diagnostic = diagnostic.substring(0, 497) + "...";
            }
            statusRows.add(new Object[] {
                e.id(),
                state.name(),
                diagnostic,
                Date.valueOf(ref),
                nowTs,
                targetGroup,
                rulePriority,
                statuses.size(),
                (int) statuses.stream()
                        .filter(x -> x == ComplianceStatus.NON_COMPLIANT)
                        .count(),
                (int) statuses.stream()
                        .filter(x -> x == ComplianceStatus.AT_RISK)
                        .count()
            });
        }

        jdbc.batchUpdate("""
                insert into obligations (id, employee_id, kind, course_id, pifor_code, target_date, compliance_status,
                    training_status, completed_late, reference_date, calculated_at, created_at, updated_at, created_by,
                    updated_by, sources, progress_percent, completion_date, warning_window_days, target_group)
                values (gen_random_uuid(), ?, 'TRAINING', ?, ?, ?, ?, ?, ?, ?, ?, now(), now(), 'system', 'system', ?, ?, ?, ?, ?)
                on conflict (employee_id, course_id) where kind = 'TRAINING' and course_id is not null do update set
                    pifor_code = excluded.pifor_code, target_date = excluded.target_date,
                    compliance_status = excluded.compliance_status, training_status = excluded.training_status,
                    completed_late = excluded.completed_late, reference_date = excluded.reference_date,
                    calculated_at = excluded.calculated_at, updated_at = now(), sources = excluded.sources,
                    progress_percent = excluded.progress_percent, completion_date = excluded.completion_date,
                    warning_window_days = excluded.warning_window_days, target_group = excluded.target_group
                """, trainingRows, new int[] {
            Types.OTHER,
            Types.OTHER,
            Types.VARCHAR,
            Types.DATE,
            Types.VARCHAR,
            Types.VARCHAR,
            Types.BOOLEAN,
            Types.DATE,
            Types.TIMESTAMP,
            Types.VARCHAR,
            Types.NUMERIC,
            Types.DATE,
            Types.INTEGER,
            Types.VARCHAR
        });
        jdbc.batchUpdate("""
                insert into obligations (id, employee_id, kind, certification_id, target_date, compliance_status,
                    reference_date, calculated_at, created_at, updated_at, created_by, updated_by, sources,
                    warning_window_days)
                values (gen_random_uuid(), ?, 'CERTIFICATION', ?, ?, ?, ?, ?, now(), now(), 'system', 'system', ?, ?)
                on conflict (employee_id, certification_id) where kind = 'CERTIFICATION' and certification_id is not null
                do update set target_date = excluded.target_date, compliance_status = excluded.compliance_status,
                    reference_date = excluded.reference_date, calculated_at = excluded.calculated_at, updated_at = now(),
                    sources = excluded.sources, warning_window_days = excluded.warning_window_days
                """, certRows, new int[] {
            Types.OTHER,
            Types.OTHER,
            Types.DATE,
            Types.VARCHAR,
            Types.DATE,
            Types.TIMESTAMP,
            Types.VARCHAR,
            Types.INTEGER
        });
        jdbc.update("delete from obligations where calculated_at is null or calculated_at <> ?", nowTs);
        jdbc.batchUpdate("""
                insert into employee_compliance_statuses (id, employee_id, status, eligibility_diagnostic, reference_date,
                    calculated_at, created_at, updated_at, created_by, updated_by, pifor_target_group,
                    pifor_rule_priority, obligation_count, non_compliant_count, at_risk_count)
                values (gen_random_uuid(), ?, ?, ?, ?, ?, now(), now(), 'system', 'system', ?, ?, ?, ?, ?)
                on conflict (employee_id) do update set status = excluded.status,
                    eligibility_diagnostic = excluded.eligibility_diagnostic, reference_date = excluded.reference_date,
                    calculated_at = excluded.calculated_at, updated_at = now(),
                    pifor_target_group = excluded.pifor_target_group, pifor_rule_priority = excluded.pifor_rule_priority,
                    obligation_count = excluded.obligation_count, non_compliant_count = excluded.non_compliant_count,
                    at_risk_count = excluded.at_risk_count
                """, statusRows, new int[] {
            Types.OTHER,
            Types.VARCHAR,
            Types.VARCHAR,
            Types.DATE,
            Types.TIMESTAMP,
            Types.VARCHAR,
            Types.INTEGER,
            Types.INTEGER,
            Types.INTEGER,
            Types.INTEGER
        });
        jdbc.update("delete from employee_compliance_statuses where calculated_at <> ?", nowTs);

        long duration = System.currentTimeMillis() - started;
        RecomputeResult result = new RecomputeResult(
                ref,
                active,
                trainingRows.size() + certRows.size(),
                bySource,
                byStatus,
                byState,
                diagnostics,
                now,
                duration);
        if (actorRole != null) {
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("referenceDate", ref.toString());
            after.put("activeEmployees", active);
            after.put("obligations", result.obligations());
            after.put("employeesByState", byState.toString());
            auditTrail.record(new AuditRecord(
                    "COMPLIANCE_RECOMPUTED",
                    "Compliance",
                    ref.toString(),
                    actorRole,
                    null,
                    after,
                    null,
                    null,
                    "Compliance recalculated for reference date " + ref));
        }
        log.info("Compliance recomputed at {}: {}", ref, result);
        return result;
    }

    /** Validated, role-relevant, and not replaced by a validated relevant renewal on or before the reference date. */
    static boolean countsAsCertificationObligation(CertRow cert, List<CertRow> all, LocalDate ref) {
        if (!"VALIDATED".equals(cert.state()) || !cert.relevant()) {
            return false;
        }
        if (cert.validatedAt() != null
                && cert.validatedAt().atZone(ZoneOffset.UTC).toLocalDate().isAfter(ref)) {
            return false;
        }
        for (CertRow other : all) {
            if (cert.id().equals(other.replaces())
                    && "VALIDATED".equals(other.state())
                    && other.relevant()
                    && (other.validatedAt() == null
                            || !other.validatedAt()
                                    .atZone(ZoneOffset.UTC)
                                    .toLocalDate()
                                    .isAfter(ref))) {
                return false;
            }
        }
        return true;
    }

    static boolean matches(ActivityRow a, CourseRow course) {
        if (course == null) {
            return false;
        }
        if (course.id().equals(a.courseId())) {
            return true;
        }
        return a.courseId() == null
                && course.provider().equals(a.provider())
                && course.contentId() != null
                && course.contentId().equals(a.contentId());
    }

    public static List<PiforRuleMatcher.Rule> loadRules(JdbcTemplate jdbc) {
        return jdbc.query(
                """
                select r.priority, r.category, bu.canonical_name, r.role_regex, g.name,
                       string_agg(c.code, '|' order by gc.sort_order) as codes
                from pifor_applicability_rules r
                left join business_units bu on bu.id = r.business_unit_id
                join pifor_target_groups g on g.id = r.target_group_id
                left join pifor_target_group_codes gc on gc.target_group_id = g.id
                left join pifor_codes c on c.id = gc.pifor_code_id
                group by r.priority, r.category, bu.canonical_name, r.role_regex, g.name
                order by r.priority
                """,
                (rs, i) -> new PiforRuleMatcher.Rule(
                        rs.getInt(1),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getString(6) == null
                                ? List.of()
                                : Arrays.asList(rs.getString(6).split("\\|"))));
    }

    /** Resolved activity evidence grouped by employee; restricted to the given employees when not null. */
    static Map<UUID, List<ActivityRow>> loadEvidence(JdbcTemplate jdbc, java.util.Collection<UUID> employeeIds) {
        Map<UUID, List<ActivityRow>> result = new HashMap<>();
        if (employeeIds != null && employeeIds.isEmpty()) {
            return result;
        }
        java.util.Set<UUID> filter = employeeIds == null ? null : new java.util.HashSet<>(employeeIds);
        jdbc.query("""
                select la.employee_id, la.course_id, p.code, la.provider_content_id, la.completed, la.completion_at,
                       la.first_completion_at, la.activity_date, la.progress_percent, la.registration_end
                from learning_activities la join learning_providers p on p.id = la.provider_id
                where la.employee_id is not null
                """, rs -> {
            UUID employeeId = rs.getObject(1, UUID.class);
            if (filter != null && !filter.contains(employeeId)) {
                return;
            }
            boolean completed = rs.getBoolean(5);
            Timestamp completion = rs.getTimestamp(6) != null ? rs.getTimestamp(6) : rs.getTimestamp(7);
            LocalDate activityDate = rs.getObject(8, LocalDate.class);
            LocalDate completionDate = completion != null
                    ? completion.toInstant().atZone(ZoneOffset.UTC).toLocalDate()
                    : completed ? activityDate : null;
            result.computeIfAbsent(employeeId, k -> new ArrayList<>())
                    .add(new ActivityRow(
                            employeeId,
                            rs.getObject(2, UUID.class),
                            rs.getString(3),
                            rs.getString(4),
                            new Evidence(completed, completionDate, activityDate, rs.getBigDecimal(9)),
                            rs.getObject(10, LocalDate.class)));
        });
        return result;
    }
}
