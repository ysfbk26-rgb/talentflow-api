package com.talentflow_api.compliance.service;

import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.compliance.service.ComplianceDtos.BusinessUnitKpiDto;
import com.talentflow_api.compliance.service.ComplianceDtos.BusinessUnitKpiReportDto;
import com.talentflow_api.compliance.service.ComplianceDtos.KpiOverviewDto;
import com.talentflow_api.compliance.service.ComplianceDtos.LearningPathProgressDto;
import com.talentflow_api.compliance.service.ComplianceDtos.RateDto;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeScope;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Single source of truth for compliance and activity KPIs (sections 3.6 and 3.7). Dashboards, exports and the AI
 * assistant must read these numbers rather than recomputing them.
 */
@Service
public class KpiService {

    private static final List<String> EMPLOYEE_STATES =
            List.of("COMPLIANT", "AT_RISK", "NON_COMPLIANT", "UNRESOLVED", "NOT_APPLICABLE");
    private static final List<String> OBLIGATION_STATES = List.of("COMPLIANT", "AT_RISK", "NON_COMPLIANT");

    record Person(UUID id, UUID managerId, UUID buId, String buName, boolean buKnown, String state) {}

    record Activity(
            UUID employeeId,
            String provider,
            String contentId,
            UUID courseId,
            BigDecimal hours,
            boolean completed,
            BigDecimal progress) {}

    record Obl(UUID employeeId, String kind, String status) {}

    private final JdbcTemplate jdbc;
    private final EmployeeAccessPolicy accessPolicy;
    private final ComplianceEngineService engine;
    private final ComplianceQueryService queries;
    private final BusinessParameterService parameters;

    public KpiService(
            JdbcTemplate jdbc,
            EmployeeAccessPolicy accessPolicy,
            ComplianceEngineService engine,
            ComplianceQueryService queries,
            BusinessParameterService parameters) {
        this.jdbc = jdbc;
        this.accessPolicy = accessPolicy;
        this.engine = engine;
        this.queries = queries;
        this.parameters = parameters;
    }

    @Transactional
    public KpiOverviewDto overview(CurrentUser user, UUID businessUnitId) {
        engine.ensureCurrent();
        EmployeeScope scope = accessPolicy.scopeFor(user);
        LocalDate start = parameters.date(BusinessParameterService.REPORTING_START);
        LocalDate end = parameters.date(BusinessParameterService.REPORTING_END);
        List<Person> people = activePeople().stream()
                .filter(inScope(scope))
                .filter(p -> businessUnitId == null || businessUnitId.equals(p.buId()))
                .toList();
        Set<UUID> ids = ids(people);
        List<Obl> obligations = obligations(ids);
        List<Activity> activities = activities(ids, start, end);

        Map<String, Long> byState = countStates(people);
        Map<String, Long> byObligation = new LinkedHashMap<>();
        for (String s : OBLIGATION_STATES) {
            byObligation.put(
                    s, obligations.stream().filter(o -> s.equals(o.status())).count());
        }
        List<Obl> training =
                obligations.stream().filter(o -> "TRAINING".equals(o.kind())).toList();
        long trainingOk = training.stream()
                .filter(o -> !"NON_COMPLIANT".equals(o.status()))
                .count();

        BigDecimal hours = BigDecimal.ZERO;
        long missing = 0;
        Set<String> distinctCourses = new HashSet<>();
        Set<String> participations = new HashSet<>();
        Map<String, Long> activityStatus = new LinkedHashMap<>();
        activityStatus.put("COMPLETED", 0L);
        activityStatus.put("IN_PROGRESS", 0L);
        activityStatus.put("NOT_STARTED", 0L);
        for (Activity a : activities) {
            if (a.hours() == null) {
                missing++;
            } else {
                hours = hours.add(a.hours());
            }
            String course = a.provider() + ":" + (a.contentId() == null ? String.valueOf(a.courseId()) : a.contentId());
            distinctCourses.add(course);
            participations.add(a.employeeId() + "|" + course);
            String status = a.completed()
                    ? "COMPLETED"
                    : a.progress() != null && a.progress().signum() > 0 ? "IN_PROGRESS" : "NOT_STARTED";
            activityStatus.merge(status, 1L, Long::sum);
        }

        List<LearningPathProgressDto> paths = queries.learningPathProgress(scope, null).stream()
                .filter(p -> ids.contains(p.employee().id()))
                .toList();
        List<BigDecimal> progressValues = paths.stream()
                .map(LearningPathProgressDto::progressPercent)
                .filter(java.util.Objects::nonNull)
                .toList();
        BigDecimal avgProgress = progressValues.isEmpty()
                ? null
                : progressValues.stream()
                        .reduce(BigDecimal.ZERO, BigDecimal::add)
                        .divide(BigDecimal.valueOf(progressValues.size()), 10, RoundingMode.HALF_UP);

        return new KpiOverviewDto(
                ComplianceScope.label(scope),
                parameters.referenceDate(),
                start,
                end,
                people.size(),
                byState,
                employeeRate(byState),
                byObligation,
                obligationRate(byObligation),
                new RateDto(trainingOk, training.size(), ComplianceRules.rate(trainingOk, training.size())),
                hours,
                missing,
                divide(hours, people.size()),
                distinctCourses.size(),
                participations.size(),
                activityStatus.get("COMPLETED"),
                activityStatus,
                paths.size(),
                paths.stream().filter(p -> "COMPLETED".equals(p.status())).count(),
                avgProgress,
                Instant.now());
    }

    @Transactional
    public BusinessUnitKpiReportDto byBusinessUnit() {
        engine.ensureCurrent();
        LocalDate start = parameters.date(BusinessParameterService.REPORTING_START);
        LocalDate end = parameters.date(BusinessParameterService.REPORTING_END);
        List<Person> people = activePeople();
        Set<UUID> ids = ids(people);
        Map<UUID, List<Obl>> obligationsByEmployee = new HashMap<>();
        for (Obl o : obligations(ids)) {
            obligationsByEmployee
                    .computeIfAbsent(o.employeeId(), k -> new ArrayList<>())
                    .add(o);
        }
        Map<UUID, BigDecimal> hoursByEmployee = new HashMap<>();
        for (Activity a : activities(ids, start, end)) {
            if (a.hours() != null) {
                hoursByEmployee.merge(a.employeeId(), a.hours(), BigDecimal::add);
            }
        }
        Map<String, List<Person>> groups = new LinkedHashMap<>();
        for (Person p : people) {
            groups.computeIfAbsent(p.buKnown() ? p.buName() : "Unknown", k -> new ArrayList<>())
                    .add(p);
        }
        List<BusinessUnitKpiDto> rows = new ArrayList<>();
        for (Map.Entry<String, List<Person>> g : groups.entrySet()) {
            rows.add(row(g.getValue(), g.getKey(), obligationsByEmployee, hoursByEmployee));
        }
        rows.sort(
                Comparator.comparing(BusinessUnitKpiDto::unknown).thenComparing(BusinessUnitKpiDto::businessUnitName));
        BusinessUnitKpiDto total = row(people, "Total", obligationsByEmployee, hoursByEmployee);
        return new BusinessUnitKpiReportDto(parameters.referenceDate(), start, end, rows, total);
    }

    private BusinessUnitKpiDto row(
            List<Person> people, String name, Map<UUID, List<Obl>> obligations, Map<UUID, BigDecimal> hours) {
        Map<String, Long> byState = countStates(people);
        Map<String, Long> byObligation = new LinkedHashMap<>();
        OBLIGATION_STATES.forEach(s -> byObligation.put(s, 0L));
        BigDecimal observed = BigDecimal.ZERO;
        for (Person p : people) {
            for (Obl o : obligations.getOrDefault(p.id(), List.of())) {
                byObligation.merge(o.status(), 1L, Long::sum);
            }
            observed = observed.add(hours.getOrDefault(p.id(), BigDecimal.ZERO));
        }
        Person first = people.isEmpty() ? null : people.getFirst();
        boolean unknown = "Unknown".equals(name);
        boolean total = "Total".equals(name);
        return new BusinessUnitKpiDto(
                unknown || total || first == null ? null : first.buId(),
                name,
                unknown,
                people.size(),
                byState,
                employeeRate(byState),
                byState.get("NON_COMPLIANT"),
                byState.get("AT_RISK"),
                obligationRate(byObligation),
                observed,
                divide(observed, people.size()));
    }

    /** Concerned employees with no Non-Compliant obligation / concerned employees (Unresolved, N/A excluded). */
    static RateDto employeeRate(Map<String, Long> byState) {
        long ok = byState.get("COMPLIANT") + byState.get("AT_RISK");
        long concerned = ok + byState.get("NON_COMPLIANT");
        return new RateDto(ok, concerned, ComplianceRules.rate(ok, concerned));
    }

    /** Compliant including At Risk obligations / all applicable obligations. */
    static RateDto obligationRate(Map<String, Long> byStatus) {
        long ok = byStatus.get("COMPLIANT") + byStatus.get("AT_RISK");
        long all = ok + byStatus.get("NON_COMPLIANT");
        return new RateDto(ok, all, ComplianceRules.rate(ok, all));
    }

    private static Map<String, Long> countStates(List<Person> people) {
        Map<String, Long> byState = new LinkedHashMap<>();
        for (String s : EMPLOYEE_STATES) {
            byState.put(s, people.stream().filter(p -> s.equals(p.state())).count());
        }
        return byState;
    }

    private static BigDecimal divide(BigDecimal value, long denominator) {
        return denominator == 0 ? null : value.divide(BigDecimal.valueOf(denominator), 10, RoundingMode.HALF_UP);
    }

    private static Set<UUID> ids(List<Person> people) {
        Set<UUID> ids = new HashSet<>();
        people.forEach(p -> ids.add(p.id()));
        return ids;
    }

    private static Predicate<Person> inScope(EmployeeScope scope) {
        return p -> switch (scope) {
            case EmployeeScope.All ignored -> true;
            case EmployeeScope.Self self -> self.employeeId().equals(p.id());
            case EmployeeScope.Team team ->
                team.managerId().equals(p.id()) || team.managerId().equals(p.managerId());
            case EmployeeScope.Nobody ignored -> false;
        };
    }

    /** Active employees on the reference date, i.e. the people that have a persisted compliance status. */
    private List<Person> activePeople() {
        return jdbc.query(
                """
                select e.id, e.manager_id, bu.id, bu.canonical_name, coalesce(bu.supported, false), s.status
                from employee_compliance_statuses s
                join employees e on e.id = s.employee_id
                left join business_units bu on bu.id = e.primary_business_unit_id
                """,
                (rs, i) -> new Person(
                        rs.getObject(1, UUID.class),
                        rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class),
                        rs.getString(4),
                        rs.getBoolean(5) && rs.getString(4) != null,
                        rs.getString(6)));
    }

    private List<Obl> obligations(Set<UUID> ids) {
        List<Obl> result = new ArrayList<>();
        jdbc.query("select employee_id, kind, compliance_status from obligations", rs -> {
            UUID id = rs.getObject(1, UUID.class);
            if (ids.contains(id)) {
                result.add(new Obl(id, rs.getString(2), rs.getString(3)));
            }
        });
        return result;
    }

    private List<Activity> activities(Set<UUID> ids, LocalDate start, LocalDate end) {
        List<Activity> result = new ArrayList<>();
        jdbc.query(
                """
                select la.employee_id, p.code, la.provider_content_id, la.course_id, la.spent_hours, la.completed,
                       la.progress_percent
                from learning_activities la join learning_providers p on p.id = la.provider_id
                where la.employee_id is not null and la.activity_date between ? and ?
                """,
                rs -> {
                    UUID id = rs.getObject(1, UUID.class);
                    if (ids.contains(id)) {
                        result.add(new Activity(
                                id,
                                rs.getString(2),
                                rs.getString(3),
                                rs.getObject(4, UUID.class),
                                rs.getBigDecimal(5),
                                rs.getBoolean(6),
                                rs.getBigDecimal(7)));
                    }
                },
                java.sql.Date.valueOf(start),
                java.sql.Date.valueOf(end));
        return result;
    }
}
