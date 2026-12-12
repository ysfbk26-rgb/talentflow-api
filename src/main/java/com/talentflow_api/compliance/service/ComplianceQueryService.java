package com.talentflow_api.compliance.service;

import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.common.web.PageResponse;
import com.talentflow_api.compliance.service.ComplianceDtos.CertificationRef;
import com.talentflow_api.compliance.service.ComplianceDtos.CourseRef;
import com.talentflow_api.compliance.service.ComplianceDtos.EmployeeComplianceSummaryDto;
import com.talentflow_api.compliance.service.ComplianceDtos.EmployeeRef;
import com.talentflow_api.compliance.service.ComplianceDtos.LearningPathProgressDto;
import com.talentflow_api.compliance.service.ComplianceDtos.ModuleProgressDto;
import com.talentflow_api.compliance.service.ComplianceDtos.ObligationDto;
import com.talentflow_api.compliance.service.ComplianceDtos.PiforCodeDto;
import com.talentflow_api.compliance.service.ComplianceDtos.PiforRuleDto;
import com.talentflow_api.compliance.service.ComplianceEngineService.ActivityRow;
import com.talentflow_api.compliance.service.ComplianceEngineService.CourseRow;
import com.talentflow_api.compliance.service.ComplianceRules.Evidence;
import com.talentflow_api.compliance.service.ComplianceRules.EvidenceSummary;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeScope;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Role-scoped reads over persisted compliance results and on-the-fly learning path progress. */
@Service
public class ComplianceQueryService {

    public record ObligationFilter(
            String complianceState, String source, UUID businessUnitId, UUID employeeId, String search) {}

    private static final Set<String> STATES = Set.of("COMPLIANT", "AT_RISK", "NON_COMPLIANT");
    private static final Set<String> SOURCES = Set.of(
            ComplianceEngineService.SOURCE_PIFOR,
            ComplianceEngineService.SOURCE_ASSIGNMENT,
            ComplianceEngineService.SOURCE_CERTIFICATION);

    private static final String OBLIGATION_FROM = """
            from obligations o
            join employees e on e.id = o.employee_id
            left join business_units bu on bu.id = e.primary_business_unit_id
            left join courses c on c.id = o.course_id
            left join learning_providers p on p.id = c.provider_id
            left join certifications ce on ce.id = o.certification_id
            """;

    private static final String OBLIGATION_SELECT = """
            select o.id, o.kind, o.sources, o.pifor_code, o.target_group, o.target_date, o.warning_window_days,
                   o.training_status, o.compliance_status, o.progress_percent, o.completion_date, o.completed_late,
                   o.reference_date, o.calculated_at,
                   e.id as e_id, e.full_name, coalesce(e.email_klx, e.email, e.client_email) as e_email,
                   bu.id as bu_id, bu.canonical_name as bu_name,
                   c.id as c_id, c.course_code, c.title, p.code as provider, c.duration_hours,
                   ce.id as ce_id, ce.certification_code, ce.name as ce_name, ce.issuer, ce.expiry_date
            """;

    private final JdbcTemplate jdbc;
    private final EmployeeAccessPolicy accessPolicy;
    private final ComplianceEngineService engine;
    private final BusinessParameterService parameters;

    public ComplianceQueryService(
            JdbcTemplate jdbc,
            EmployeeAccessPolicy accessPolicy,
            ComplianceEngineService engine,
            BusinessParameterService parameters) {
        this.jdbc = jdbc;
        this.accessPolicy = accessPolicy;
        this.engine = engine;
        this.parameters = parameters;
    }

    @Transactional
    // S2077 reviewed: every user-supplied value is bound through a '?' JDBC parameter; only compile-time constant
    // SQL fragments (static column names, scope/filter clauses) are concatenated, never request input.
    @SuppressWarnings("java:S2077")
    public PageResponse<ObligationDto> obligations(CurrentUser user, ObligationFilter filter, int page, int size) {
        engine.ensureCurrent();
        List<Object> args = new ArrayList<>();
        StringBuilder where = obligationWhere(user, filter, args);
        Long total = jdbc.queryForObject("select count(*) " + OBLIGATION_FROM + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<ObligationDto> content = jdbc.query(
                OBLIGATION_SELECT + OBLIGATION_FROM + where
                        + " order by case o.compliance_status when 'NON_COMPLIANT' then 0 when 'AT_RISK' then 1 else 2 end,"
                        + " o.target_date nulls last, e.full_name, o.id limit ? offset ?",
                (rs, i) -> obligation(rs),
                pageArgs.toArray());
        long totalElements = total == null ? 0 : total;
        int totalPages = (int) ((totalElements + size - 1) / size);
        return new PageResponse<>(content, page, size, totalElements, totalPages);
    }

    private StringBuilder obligationWhere(CurrentUser user, ObligationFilter filter, List<Object> args) {
        EmployeeScope scope = accessPolicy.scopeFor(user);
        StringBuilder where = new StringBuilder(" where ").append(ComplianceScope.clause(scope, args));
        if (filter.complianceState() != null && STATES.contains(filter.complianceState())) {
            where.append(" and o.compliance_status = ?");
            args.add(filter.complianceState());
        }
        if (filter.source() != null && SOURCES.contains(filter.source())) {
            where.append(" and o.sources like ?");
            args.add("%" + filter.source() + "%");
        }
        if (filter.businessUnitId() != null) {
            where.append(" and e.primary_business_unit_id = ?");
            args.add(filter.businessUnitId());
        }
        if (filter.employeeId() != null) {
            where.append(" and e.id = ?");
            args.add(filter.employeeId());
        }
        if (filter.search() != null && !filter.search().isBlank()) {
            String like = "%" + filter.search().strip().toLowerCase(Locale.ROOT) + "%";
            where.append(" and (lower(e.full_name) like ? or lower(coalesce(e.email_klx, e.email, '')) like ?"
                    + " or lower(coalesce(c.title, ce.name, '')) like ? or lower(coalesce(c.course_code, '')) like ?"
                    + " or lower(coalesce(o.pifor_code, '')) like ?)");
            for (int i = 0; i < 5; i++) {
                args.add(like);
            }
        }
        return where;
    }

    private static final String[] CSV_HEADER = {
        "Employee ID", "Employee Name", "Work Email", "Business Unit", "Obligation Kind", "Sources", "Course Code",
        "Course Title", "Provider", "Certification", "PIFOR Code", "Target Group", "Target Date", "Training Status",
        "Compliance Status", "Progress %", "Completion Date", "Completed Late", "Reference Date"
    };

    /**
     * AT14: role-scoped obligations export with the same filters as the list. Only work identity and learning data;
     * no date of birth, nationality, gender or private notes.
     */
    @Transactional
    // S2077 reviewed: every user-supplied value is bound through a '?' JDBC parameter; only compile-time constant
    // SQL fragments (static column names, scope/filter clauses) are concatenated, never request input.
    @SuppressWarnings("java:S2077")
    public byte[] obligationsCsv(CurrentUser user, ObligationFilter filter) {
        if (user.role() == com.talentflow_api.common.security.AppRole.FINANCE) {
            throw new com.talentflow_api.common.error.DomainException(
                    "not-allowed",
                    org.springframework.http.HttpStatus.FORBIDDEN,
                    "Finance cannot export compliance obligations");
        }
        engine.ensureCurrent();
        List<Object> args = new ArrayList<>();
        StringBuilder where = obligationWhere(user, filter, args);
        StringBuilder out = new StringBuilder("\uFEFF");
        out.append(String.join(",", CSV_HEADER)).append("\r\n");
        jdbc.query(
                OBLIGATION_SELECT + OBLIGATION_FROM + where
                        + " order by e.full_name, o.target_date nulls last, o.id limit 200000",
                rs -> {
                    ObligationDto o = obligation(rs);
                    List<Object> cells = new ArrayList<>();
                    cells.add(o.employee().id());
                    cells.add(o.employee().fullName());
                    cells.add(o.employee().email());
                    cells.add(o.employee().businessUnitName());
                    cells.add(o.kind());
                    cells.add(String.join("|", o.sources()));
                    cells.add(o.course() == null ? null : o.course().courseCode());
                    cells.add(o.course() == null ? null : o.course().title());
                    cells.add(o.course() == null ? null : o.course().provider());
                    cells.add(
                            o.certification() == null ? null : o.certification().name());
                    cells.add(o.piforCode());
                    cells.add(o.targetGroup());
                    cells.add(o.targetDate());
                    cells.add(o.trainingStatus());
                    cells.add(o.complianceStatus());
                    cells.add(
                            o.progressPercent() == null
                                    ? null
                                    : o.progressPercent().toPlainString());
                    cells.add(o.completionDate());
                    cells.add(o.completedLate());
                    cells.add(o.referenceDate());
                    for (int i = 0; i < cells.size(); i++) {
                        if (i > 0) {
                            out.append(',');
                        }
                        out.append(csvCell(cells.get(i)));
                    }
                    out.append("\r\n");
                },
                args.toArray());
        return out.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    static String csvCell(Object value) {
        if (value == null) {
            return "";
        }
        String s = value.toString();
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    @Transactional
    // S2077 reviewed: every user-supplied value is bound through a '?' JDBC parameter; only compile-time constant
    // SQL fragments (static column names, scope/filter clauses) are concatenated, never request input.
    @SuppressWarnings("java:S2077")
    public EmployeeComplianceSummaryDto employeeSummary(CurrentUser user, UUID employeeId) {
        engine.ensureCurrent();
        EmployeeScope scope = accessPolicy.scopeFor(user);
        List<Object> args = new ArrayList<>();
        String clause = ComplianceScope.clause(scope, args);
        args.add(employeeId);
        List<EmployeeRef> refs = jdbc.query(
                "select e.id, e.full_name, coalesce(e.email_klx, e.email, e.client_email) as email, bu.id as bu_id,"
                        + " bu.canonical_name from employees e left join business_units bu on bu.id = e.primary_business_unit_id"
                        + " where " + clause + " and e.id = ?",
                (rs, i) -> new EmployeeRef(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getObject(4, UUID.class),
                        rs.getString(5)),
                args.toArray());
        if (refs.isEmpty()) {
            throw new ResourceNotFoundException("Employee", employeeId);
        }
        EmployeeRef ref = refs.getFirst();
        List<ObligationDto> obligations = jdbc.query(
                OBLIGATION_SELECT + OBLIGATION_FROM
                        + " where e.id = ? order by case o.compliance_status when 'NON_COMPLIANT' then 0"
                        + " when 'AT_RISK' then 1 else 2 end, o.target_date nulls last",
                (rs, i) -> obligation(rs),
                employeeId);
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (String s : List.of("COMPLIANT", "AT_RISK", "NON_COMPLIANT")) {
            byStatus.put(
                    s,
                    obligations.stream()
                            .filter(o -> s.equals(o.complianceStatus()))
                            .count());
        }
        List<Map<String, Object>> status = jdbc.queryForList(
                "select status, eligibility_diagnostic, pifor_target_group, pifor_rule_priority, reference_date,"
                        + " calculated_at from employee_compliance_statuses where employee_id = ?",
                employeeId);
        Map<String, Object> s = status.isEmpty() ? Map.of() : status.getFirst();
        Object calculated = s.get("calculated_at");
        Object refDate = s.get("reference_date");
        return new EmployeeComplianceSummaryDto(
                ref,
                status.isEmpty() ? "INACTIVE" : (String) s.get("status"),
                (String) s.get("eligibility_diagnostic"),
                (String) s.get("pifor_target_group"),
                (Integer) s.get("pifor_rule_priority"),
                refDate == null ? parameters.referenceDate() : ((java.sql.Date) refDate).toLocalDate(),
                calculated == null ? null : ((Timestamp) calculated).toInstant(),
                obligations.size(),
                byStatus,
                obligations,
                learningPathProgress(new EmployeeScope.Self(employeeId), null));
    }

    @Transactional(readOnly = true)
    // S2077 reviewed: every user-supplied value is bound through a '?' JDBC parameter; only compile-time constant
    // SQL fragments (static column names, scope/filter clauses) are concatenated, never request input.
    @SuppressWarnings("java:S2077")
    public List<LearningPathProgressDto> learningPathProgress(CurrentUser user, UUID employeeId) {
        return learningPathProgress(accessPolicy.scopeFor(user), employeeId);
    }

    // S2077 reviewed: user values (employee id, scope ids) are bound through '?' JDBC parameters; only constant SQL
    // fragments from ComplianceScope.clause are concatenated.
    @SuppressWarnings("java:S2077")
    List<LearningPathProgressDto> learningPathProgress(EmployeeScope scope, UUID employeeId) {
        LocalDate ref = parameters.referenceDate();
        List<Object> args = new ArrayList<>();
        String clause = ComplianceScope.clause(scope, args);
        String extra = "";
        if (employeeId != null) {
            extra = " and e.id = ?";
            args.add(employeeId);
        }
        record Row(
                UUID assignmentId,
                String code,
                EmployeeRef employee,
                UUID pathId,
                String pathCode,
                String pathName,
                LocalDate assigned,
                LocalDate target) {}
        List<Row> rows = jdbc.query(
                "select a.id, a.assignment_code, e.id as e_id, e.full_name, coalesce(e.email_klx, e.email, e.client_email),"
                        + " bu.id as bu_id, bu.canonical_name, lp.id as lp_id, lp.path_code, lp.name, a.assigned_date, a.target_date"
                        + " from learning_path_assignments a join employees e on e.id = a.employee_id"
                        + " join learning_paths lp on lp.id = a.learning_path_id"
                        + " left join business_units bu on bu.id = e.primary_business_unit_id"
                        + " where " + clause + extra + " order by e.full_name, lp.path_code",
                (rs, i) -> new Row(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        new EmployeeRef(
                                rs.getObject(3, UUID.class),
                                rs.getString(4),
                                rs.getString(5),
                                rs.getObject(6, UUID.class),
                                rs.getString(7)),
                        rs.getObject(8, UUID.class),
                        rs.getString(9),
                        rs.getString(10),
                        rs.getObject(11, LocalDate.class),
                        rs.getObject(12, LocalDate.class)),
                args.toArray());
        if (rows.isEmpty()) {
            return List.of();
        }
        record ModuleRow(String moduleCode, int seq, boolean mandatory, CourseRef course, CourseRow match) {}
        Map<UUID, List<ModuleRow>> modulesByPath = new HashMap<>();
        jdbc.query(
                "select m.learning_path_id, m.module_code, m.sequence_no, m.mandatory, c.id, c.course_code, c.title,"
                        + " p.code, c.duration_hours, c.provider_content_id from learning_path_modules m"
                        + " join courses c on c.id = m.course_id join learning_providers p on p.id = c.provider_id"
                        + " order by m.sequence_no",
                rs -> {
                    UUID courseId = rs.getObject(5, UUID.class);
                    modulesByPath
                            .computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>())
                            .add(new ModuleRow(
                                    rs.getString(2),
                                    rs.getInt(3),
                                    rs.getBoolean(4),
                                    new CourseRef(
                                            courseId,
                                            rs.getString(6),
                                            rs.getString(7),
                                            rs.getString(8),
                                            rs.getBigDecimal(9)),
                                    new CourseRow(courseId, rs.getBigDecimal(9), rs.getString(8), rs.getString(10))));
                });
        Map<UUID, List<ActivityRow>> evidence = ComplianceEngineService.loadEvidence(
                jdbc, rows.stream().map(r -> r.employee().id()).toList());
        List<LearningPathProgressDto> result = new ArrayList<>();
        for (Row row : rows) {
            List<ModuleProgressDto> modules = new ArrayList<>();
            List<LearningPathCalculator.ModuleState> states = new ArrayList<>();
            for (ModuleRow m : modulesByPath.getOrDefault(row.pathId(), List.of())) {
                List<Evidence> matched = evidence.getOrDefault(row.employee().id(), List.of()).stream()
                        .filter(a -> ComplianceEngineService.matches(a, m.match()))
                        .map(ActivityRow::evidence)
                        .toList();
                EvidenceSummary s = ComplianceRules.summarize(matched, ref);
                states.add(new LearningPathCalculator.ModuleState(m.mandatory(), s.completed(), s.progress()));
                modules.add(new ModuleProgressDto(
                        m.moduleCode(),
                        m.seq(),
                        m.mandatory(),
                        m.course(),
                        s.completed(),
                        s.completionDate(),
                        s.progress()));
            }
            LearningPathCalculator.Progress progress = LearningPathCalculator.compute(states);
            boolean overdue = row.target() != null
                    && row.target().isBefore(ref)
                    && !"COMPLETED".equals(progress.status())
                    && progress.mandatoryTotal() > 0;
            result.add(new LearningPathProgressDto(
                    row.assignmentId(),
                    row.code(),
                    row.employee(),
                    row.pathId(),
                    row.pathCode(),
                    row.pathName(),
                    row.assigned(),
                    row.target(),
                    progress.mandatoryTotal(),
                    progress.mandatoryCompleted(),
                    progress.progressPercent(),
                    progress.status(),
                    overdue,
                    progress.diagnostic(),
                    modules));
        }
        return result;
    }

    @Transactional
    public List<PiforRuleDto> piforRules() {
        engine.ensureCurrent();
        Map<String, List<PiforCodeDto>> mappingByCode = new HashMap<>();
        jdbc.query(
                "select pc.code, m.course_code, c.title, m.initial_deadline_days from pifor_course_mappings m"
                        + " join pifor_codes pc on pc.id = m.pifor_code_id left join courses c on c.course_code = m.course_code",
                rs -> {
                    mappingByCode
                            .computeIfAbsent(rs.getString(1), k -> new ArrayList<>())
                            .add(new PiforCodeDto(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4)));
                });
        Map<Integer, Long> matched = new HashMap<>();
        jdbc.query(
                "select pifor_rule_priority, count(*) from employee_compliance_statuses"
                        + " where pifor_rule_priority is not null group by pifor_rule_priority",
                rs -> {
                    matched.put(rs.getInt(1), rs.getLong(2));
                });
        return ComplianceEngineService.loadRules(jdbc).stream()
                .map(rule -> new PiforRuleDto(
                        rule.priority(),
                        rule.category(),
                        rule.businessUnit() == null ? "*" : rule.businessUnit(),
                        rule.roleRegex(),
                        rule.targetGroup(),
                        rule.normalizedCodes().stream()
                                .map(code -> mappingByCode
                                        .getOrDefault(code, List.of(new PiforCodeDto(code, null, null, null)))
                                        .getFirst())
                                .toList(),
                        matched.getOrDefault(rule.priority(), 0L)))
                .toList();
    }

    private static ObligationDto obligation(ResultSet rs) throws SQLException {
        UUID courseId = rs.getObject("c_id", UUID.class);
        UUID certId = rs.getObject("ce_id", UUID.class);
        String sources = rs.getString("sources");
        Timestamp calculated = rs.getTimestamp("calculated_at");
        return new ObligationDto(
                rs.getObject("id", UUID.class),
                new EmployeeRef(
                        rs.getObject("e_id", UUID.class),
                        rs.getString("full_name"),
                        rs.getString("e_email"),
                        rs.getObject("bu_id", UUID.class),
                        rs.getString("bu_name")),
                rs.getString("kind"),
                sources == null ? List.of() : Arrays.asList(sources.split(",")),
                courseId == null
                        ? null
                        : new CourseRef(
                                courseId,
                                rs.getString("course_code"),
                                rs.getString("title"),
                                rs.getString("provider"),
                                rs.getBigDecimal("duration_hours")),
                certId == null
                        ? null
                        : new CertificationRef(
                                certId,
                                rs.getString("certification_code"),
                                rs.getString("ce_name"),
                                rs.getString("issuer"),
                                rs.getObject("expiry_date", LocalDate.class)),
                rs.getString("pifor_code"),
                rs.getString("target_group"),
                rs.getObject("target_date", LocalDate.class),
                (Integer) rs.getObject("warning_window_days"),
                rs.getString("training_status"),
                rs.getString("compliance_status"),
                rs.getBigDecimal("progress_percent"),
                rs.getObject("completion_date", LocalDate.class),
                (Boolean) rs.getObject("completed_late"),
                rs.getObject("reference_date", LocalDate.class),
                calculated == null ? null : calculated.toInstant());
    }
}
