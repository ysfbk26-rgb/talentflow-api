package com.talentflow_api.ai.service;

import com.talentflow_api.ai.service.ForesightService.OpenObligation;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.compliance.service.ComplianceEngineService;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeScope;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Time slider for future mode: the expected employee compliance rate for every day from the reference date to +90
 * days, with and without "remind everyone today". It reuses the foresight score as the chance that an open obligation
 * is missed, so the slider, the risk list and (at day 0) the KPI dashboard tell the same story.
 */
@Service
public class ForesightTimelineService {

    /** Share of misses a reminder today is assumed to prevent on obligations that are not yet due. */
    static final double REMINDER_MISS_CUT = 0.40;
    /** Share of overdue people assumed to catch up on everything overdue within RECOVERY_DAYS after a reminder. */
    static final double REMINDER_RECOVERY = 0.30;

    static final int RECOVERY_DAYS = 30;

    public record TimelinePointDto(
            int day,
            LocalDate date,
            BigDecimal complianceRate,
            BigDecimal complianceRateNudged,
            long nonCompliant,
            long nonCompliantNudged,
            int deadlinesDue) {}

    public record TimelineDto(
            String scope,
            LocalDate referenceDate,
            long concernedEmployees,
            List<TimelinePointDto> points,
            String method,
            String assumptions) {}

    private final JdbcTemplate jdbc;
    private final EmployeeAccessPolicy accessPolicy;
    private final ComplianceEngineService engine;
    private final BusinessParameterService parameters;
    private final ForesightService foresight;

    public ForesightTimelineService(
            JdbcTemplate jdbc,
            EmployeeAccessPolicy accessPolicy,
            ComplianceEngineService engine,
            BusinessParameterService parameters,
            ForesightService foresight) {
        this.jdbc = jdbc;
        this.accessPolicy = accessPolicy;
        this.engine = engine;
        this.parameters = parameters;
        this.foresight = foresight;
    }

    @Transactional
    // S2077 reviewed: every user-supplied value is bound through a '?' JDBC parameter; only compile-time constant
    // SQL fragments (static column names, scope/filter clauses) are concatenated, never request input.
    @SuppressWarnings("java:S2077")
    public TimelineDto timeline(CurrentUser user) {
        engine.ensureCurrent();
        LocalDate ref = parameters.referenceDate();
        EmployeeScope scope = accessPolicy.scopeFor(user);

        // Same population as the KPI compliance rate: active employees with at least one obligation.
        List<Object> args = new ArrayList<>();
        String clause = ForesightService.clause(scope, args);
        Set<UUID> concerned = new HashSet<>(jdbc.queryForList(
                "select e.id from employee_compliance_statuses s join employees e on e.id = s.employee_id"
                        + " where e.active and s.status in ('COMPLIANT', 'AT_RISK', 'NON_COMPLIANT') and " + clause,
                UUID.class,
                args.toArray()));

        Map<UUID, LocalDate> lastActivity = foresight.lastActivity(scope, ref);
        Map<UUID, List<double[]>> byEmployee = new HashMap<>();
        List<Integer> deadlines = new ArrayList<>();
        for (OpenObligation o : foresight.openObligations(scope, null)) {
            if (!concerned.contains(o.employeeId())) {
                continue;
            }
            LocalDate last = lastActivity.get(o.employeeId());
            Integer idle = last == null ? null : (int) Math.max(0, ChronoUnit.DAYS.between(last, ref));
            int score = ForesightService.score(o, idle, ref);
            if (score < 0) {
                continue; // no deadline inside the horizon: cannot turn non-compliant in the window
            }
            boolean overdue = score == 100;
            int daysLeft = o.targetDate() == null ? -1 : (int) ChronoUnit.DAYS.between(ref, o.targetDate());
            if (!overdue) {
                deadlines.add(daysLeft);
            }
            byEmployee
                    .computeIfAbsent(o.employeeId(), k -> new ArrayList<>())
                    .add(new double[] {overdue ? -1 : daysLeft, score / 100.0});
        }

        long total = concerned.size();
        long untouched = total - byEmployee.size(); // concerned, nothing open: compliant all along
        List<TimelinePointDto> points = new ArrayList<>();
        for (int t = 0; t <= ForesightService.HORIZON_DAYS; t++) {
            double ok = 0;
            double okNudged = 0;
            for (List<double[]> list : byEmployee.values()) {
                // People catch up as a whole: one reminder, then they clear everything that is overdue.
                boolean hasOverdue = list.stream().anyMatch(ob -> ob[0] < 0);
                double p = hasOverdue ? 0 : 1;
                double pn = hasOverdue ? REMINDER_RECOVERY * Math.min(1.0, (double) t / RECOVERY_DAYS) : 1;
                for (double[] ob : list) {
                    if (ob[0] >= 0) {
                        p *= stillCompliant(ob, t, false);
                        pn *= stillCompliant(ob, t, true);
                    }
                }
                ok += p;
                okNudged += pn;
            }
            int day = t;
            int due = (int) deadlines.stream().filter(d -> d >= 0 && d < day).count();
            points.add(new TimelinePointDto(
                    t,
                    ref.plusDays(t),
                    rate(untouched + ok, total),
                    rate(untouched + okNudged, total),
                    Math.round(byEmployee.size() - ok),
                    Math.round(byEmployee.size() - okNudged),
                    due));
        }
        return new TimelineDto(
                switch (scope) {
                    case EmployeeScope.All ignored -> "ORGANIZATION";
                    case EmployeeScope.Self ignored -> "SELF";
                    case EmployeeScope.Team ignored -> "TEAM";
                    case EmployeeScope.Nobody ignored -> "NONE";
                },
                ref,
                total,
                points,
                "Day 0 is today's compliance rate. Each later day applies every deadline that has passed, using the"
                        + " foresight score as the chance that the obligation is missed.",
                "If everyone is reminded today: " + Math.round(REMINDER_MISS_CUT * 100)
                        + "% fewer missed deadlines, and " + Math.round(REMINDER_RECOVERY * 100)
                        + "% of overdue people catch up within " + RECOVERY_DAYS + " days. These are planning"
                        + " assumptions, not measured results.");
    }

    /**
     * Chance that one obligation that is not yet due is still not non-compliant on day t. ob[0] = days until the
     * deadline, ob[1] = chance of missing it (the foresight score / 100).
     */
    static double stillCompliant(double[] ob, int t, boolean nudged) {
        if (t <= ob[0]) {
            return 1.0; // the deadline has not passed yet: due today still counts as at risk, not overdue
        }
        double miss = nudged ? ob[1] * (1 - REMINDER_MISS_CUT) : ob[1];
        return 1.0 - miss;
    }

    private static BigDecimal rate(double numerator, long denominator) {
        if (denominator == 0) {
            return null;
        }
        return BigDecimal.valueOf(numerator * 100.0 / denominator).setScale(4, RoundingMode.HALF_UP);
    }
}
