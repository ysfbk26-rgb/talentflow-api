package com.talentflow_api.ai.service;

import com.talentflow_api.common.audit.AuditRecord;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.compliance.service.ComplianceDtos.BusinessUnitKpiDto;
import com.talentflow_api.compliance.service.ComplianceDtos.KpiOverviewDto;
import com.talentflow_api.compliance.service.ComplianceEngineService;
import com.talentflow_api.compliance.service.KpiService;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.notifications.service.NotificationService;
import com.talentflow_api.notifications.service.NotificationService.NewNotification;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeScope;
import com.talentflow_api.requests.domain.NotificationType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * "Future mode" foresight: a predictive "likely to miss" score per employee and one next best action, both computed
 * deterministically from the persisted compliance results and learning evidence (no external model). Scoped exactly
 * like the dashboards: Employee sees self, Manager sees direct reports, Training and Finance see the organization.
 */
@Service
public class ForesightService {

    /** Only obligations due within this many days count towards the prediction. */
    static final int HORIZON_DAYS = 90;

    static final int HIGH = 70;
    static final int MEDIUM = 45;

    public record RiskObligationDto(
            UUID obligationId,
            String title,
            String source,
            LocalDate targetDate,
            Integer daysLeft,
            BigDecimal progressPercent,
            String complianceStatus) {}

    public record EmployeeRiskDto(
            UUID employeeId,
            String fullName,
            String businessUnit,
            int score,
            String level,
            List<String> reasons,
            Integer daysSinceActivity,
            LocalDate lastActivityDate,
            int openObligations,
            RiskObligationDto driver) {}

    public record NextBestActionDto(
            String headline,
            String detail,
            String tone,
            String actionKind,
            String actionLabel,
            String actionRoute,
            String showLabel,
            String showRoute,
            int affectedEmployees) {}

    public record PulseDto(
            long activeHeadcount,
            BigDecimal complianceRate,
            long compliant,
            long atRisk,
            long nonCompliant,
            BigDecimal observedHours,
            BigDecimal averageHours,
            String weakestBusinessUnit,
            BigDecimal weakestBusinessUnitRate) {}

    public record ForesightDto(
            String scope,
            String role,
            LocalDate referenceDate,
            NextBestActionDto nextAction,
            PulseDto pulse,
            Map<String, Long> riskLevels,
            List<EmployeeRiskDto> risks,
            List<String> brief,
            String method,
            Instant calculatedAt) {}

    public record ActResultDto(int notified, int alreadyNotified, int targeted, String message) {}

    record OpenObligation(
            UUID id,
            UUID employeeId,
            String employeeName,
            String businessUnit,
            String title,
            String source,
            LocalDate targetDate,
            BigDecimal progress,
            String complianceStatus) {}

    private final JdbcTemplate jdbc;
    private final EmployeeAccessPolicy accessPolicy;
    private final ComplianceEngineService engine;
    private final KpiService kpis;
    private final BusinessParameterService parameters;
    private final NotificationService notifications;
    private final AuditTrail auditTrail;
    private final ObjectMapper mapper;

    public ForesightService(
            JdbcTemplate jdbc,
            EmployeeAccessPolicy accessPolicy,
            ComplianceEngineService engine,
            KpiService kpis,
            BusinessParameterService parameters,
            NotificationService notifications,
            AuditTrail auditTrail,
            ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.accessPolicy = accessPolicy;
        this.engine = engine;
        this.kpis = kpis;
        this.parameters = parameters;
        this.notifications = notifications;
        this.auditTrail = auditTrail;
        this.mapper = mapper;
    }

    @Transactional
    public ForesightDto foresight(CurrentUser user) {
        engine.ensureCurrent();
        LocalDate ref = parameters.referenceDate();
        EmployeeScope scope = accessPolicy.scopeFor(user);
        List<EmployeeRiskDto> risks = risks(user, scope, ref);
        Map<String, Long> levels = new LinkedHashMap<>();
        for (String l : List.of("OVERDUE", "HIGH", "MEDIUM", "LOW")) {
            levels.put(l, risks.stream().filter(r -> r.level().equals(l)).count());
        }
        PulseDto pulse = pulse(user, scope);
        NextBestActionDto action = nextAction(user, scope, ref, risks, pulse);
        remember(user, scope, action);
        return new ForesightDto(
                label(scope),
                user.role().name(),
                ref,
                action,
                pulse,
                levels,
                risks.stream().limit(50).toList(),
                brief(user, scope, ref, action, pulse, levels, risks),
                "Score 0-100 per open obligation due within " + HORIZON_DAYS
                        + " days: 45% deadline pressure, 30% work still to do, 25% days since the last learning"
                        + " activity. The employee keeps their highest score.",
                Instant.now());
    }

    /** "Do it": one in-app reminder per likely-to-miss employee, at most once per obligation and reference date. */
    @Transactional
    public ActResultDto nudge(CurrentUser user) {
        if (user.role() != AppRole.MANAGER && user.role() != AppRole.TRAINING) {
            throw new DomainException(
                    "FORESIGHT_ACTION_FORBIDDEN",
                    HttpStatus.FORBIDDEN,
                    "Only Managers and Training can send reminders.");
        }
        engine.ensureCurrent();
        LocalDate ref = parameters.referenceDate();
        EmployeeScope scope = accessPolicy.scopeFor(user);
        List<EmployeeRiskDto> targets = risks(user, scope, ref).stream()
                .filter(r -> r.level().equals("HIGH"))
                .filter(r -> r.driver() != null)
                .toList();
        int sent = 0;
        for (EmployeeRiskDto r : targets) {
            RiskObligationDto d = r.driver();
            String when = d.daysLeft() == null
                    ? "as soon as possible"
                    : d.daysLeft() < 0 ? "it is overdue since " + d.targetDate() : "it is due on " + d.targetDate();
            boolean inserted = notifications.notify(new NewNotification(
                    r.employeeId(),
                    null,
                    NotificationType.REMINDER,
                    "Reminder: " + shortTitle(d.title()),
                    "Please plan time for \"" + shortTitle(d.title()) + "\": " + when + ". "
                            + String.join(
                                    " ", r.reasons().subList(1, r.reasons().size())),
                    "OBLIGATION",
                    d.obligationId().toString(),
                    "foresight-reminder:" + d.obligationId() + ":" + ref));
            if (inserted) {
                sent++;
            }
        }
        auditTrail.record(new AuditRecord(
                "FORESIGHT_REMINDERS_SENT",
                "FORESIGHT",
                label(scope),
                user.role().name(),
                null,
                Map.of("targeted", targets.size(), "notified", sent, "referenceDate", ref.toString()),
                null,
                null,
                "Reminders sent from future mode"));
        int already = targets.size() - sent;
        String message = targets.isEmpty()
                ? "Nobody is likely to miss a deadline right now, so no reminder was needed."
                : sent == 0
                        ? "Everyone on the list was already reminded for this reference date."
                        : "Sent " + sent + " reminder" + (sent == 1 ? "" : "s") + "."
                                + (already > 0 ? " " + already + " already had one." : "");
        return new ActResultDto(sent, already, targets.size(), message);
    }

    // ---------------------------------------------------------------- scoring

    List<EmployeeRiskDto> risks(CurrentUser user, EmployeeScope scope, LocalDate ref) {
        UUID exclude =
                user.role() == AppRole.MANAGER && scope instanceof EmployeeScope.Team team ? team.managerId() : null;
        List<OpenObligation> open = openObligations(scope, exclude);
        if (open.isEmpty()) {
            return List.of();
        }
        return score(open, lastActivity(scope, ref), ref);
    }

    /** Open obligations in scope: not completed with a deadline, or already at risk / non-compliant. */
    // S2077 reviewed: every user-supplied value is bound through a '?' JDBC parameter; only compile-time constant
    // SQL fragments (static column names, scope/filter clauses) are concatenated, never request input.
    @SuppressWarnings("java:S2077")
    List<OpenObligation> openObligations(EmployeeScope scope, UUID excludeEmployee) {
        List<Object> args = new ArrayList<>();
        String clause = clause(scope, args);
        if (excludeEmployee != null) {
            clause += " and e.id <> ?";
            args.add(excludeEmployee);
        }
        return jdbc.query(
                """
                select o.id, e.id as e_id, e.full_name, bu.canonical_name,
                       coalesce(c.title, ce.name, o.pifor_code, 'Obligation') as title,
                       coalesce(o.sources, o.kind) as source, o.target_date, o.progress_percent, o.compliance_status
                from obligations o
                join employees e on e.id = o.employee_id and e.active
                left join business_units bu on bu.id = e.primary_business_unit_id
                left join courses c on c.id = o.course_id
                left join certifications ce on ce.id = o.certification_id
                where %s
                  and (o.compliance_status in ('AT_RISK', 'NON_COMPLIANT')
                       or (coalesce(o.training_status, 'NOT_STARTED') <> 'COMPLETED' and o.target_date is not null))
                """.formatted(clause),
                (rs, i) -> new OpenObligation(
                        rs.getObject(1, UUID.class),
                        rs.getObject(2, UUID.class),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getString(6),
                        toLocal(rs.getDate(7)),
                        rs.getBigDecimal(8),
                        rs.getString(9)),
                args.toArray());
    }

    private List<EmployeeRiskDto> score(List<OpenObligation> open, Map<UUID, LocalDate> lastActivity, LocalDate ref) {
        Map<UUID, List<OpenObligation>> byEmployee = new LinkedHashMap<>();
        open.forEach(o -> byEmployee
                .computeIfAbsent(o.employeeId(), k -> new ArrayList<>())
                .add(o));
        List<EmployeeRiskDto> out = new ArrayList<>();
        for (List<OpenObligation> list : byEmployee.values()) {
            OpenObligation first = list.getFirst();
            LocalDate last = lastActivity.get(first.employeeId());
            Integer idle = last == null ? null : (int) Math.max(0, ChronoUnit.DAYS.between(last, ref));
            OpenObligation driver = null;
            int best = -1;
            for (OpenObligation o : list) {
                int s = score(o, idle, ref);
                if (s > best) {
                    best = s;
                    driver = o;
                }
            }
            if (best < 0 || driver == null) {
                continue;
            }
            Integer daysLeft =
                    driver.targetDate() == null ? null : (int) ChronoUnit.DAYS.between(ref, driver.targetDate());
            String level = "NON_COMPLIANT".equals(driver.complianceStatus()) || (daysLeft != null && daysLeft < 0)
                    ? "OVERDUE"
                    : best >= HIGH ? "HIGH" : best >= MEDIUM ? "MEDIUM" : "LOW";
            out.add(new EmployeeRiskDto(
                    first.employeeId(),
                    first.employeeName(),
                    first.businessUnit(),
                    best,
                    level,
                    reasons(driver, daysLeft, idle, list.size(), ref),
                    idle,
                    last,
                    list.size(),
                    new RiskObligationDto(
                            driver.id(),
                            driver.title(),
                            sourceLabel(driver.source()),
                            driver.targetDate(),
                            daysLeft,
                            driver.progress(),
                            driver.complianceStatus())));
        }
        out.sort(Comparator.comparingInt(ForesightService::levelRank)
                .thenComparing(Comparator.comparingInt(EmployeeRiskDto::score).reversed())
                .thenComparing(EmployeeRiskDto::fullName));
        return out;
    }

    /** -1 when the obligation does not count (no deadline inside the horizon and not overdue). */
    static int score(OpenObligation o, Integer idleDays, LocalDate ref) {
        if ("NON_COMPLIANT".equals(o.complianceStatus())) {
            return 100;
        }
        if (o.targetDate() == null) {
            return -1;
        }
        long daysLeft = ChronoUnit.DAYS.between(ref, o.targetDate());
        if (daysLeft < 0) {
            return 100;
        }
        if (daysLeft > HORIZON_DAYS) {
            return -1;
        }
        double progress = o.progress() == null
                ? 0
                : Math.min(100, Math.max(0, o.progress().doubleValue()));
        double pressure = 1.0 - (double) daysLeft / HORIZON_DAYS;
        double gap = (100 - progress) / 100.0;
        double idle = idleDays == null ? 1.0 : Math.min(1.0, idleDays / 60.0);
        double s = 100 * (0.45 * pressure + 0.30 * gap + 0.25 * idle);
        return (int) Math.round(Math.min(98, Math.max(0, s)));
    }

    private static List<String> reasons(
            OpenObligation d, Integer daysLeft, Integer idle, int openCount, LocalDate ref) {
        List<String> r = new ArrayList<>();
        String title = shortTitle(d.title());
        if (daysLeft == null) {
            r.add("\"" + title + "\" is overdue.");
        } else if (daysLeft < 0) {
            r.add("\"" + title + "\" was due " + (-daysLeft) + " day" + (daysLeft == -1 ? "" : "s") + " ago.");
        } else if (daysLeft == 0) {
            r.add("\"" + title + "\" is due today.");
        } else {
            r.add("\"" + title + "\" is due in " + daysLeft + " day" + (daysLeft == 1 ? "" : "s") + ".");
        }
        int pct = d.progress() == null
                ? 0
                : d.progress().setScale(0, RoundingMode.HALF_UP).intValue();
        r.add(pct == 0 ? "Not started yet." : "Only " + pct + "% done.");
        if (idle == null) {
            r.add("No learning activity on record.");
        } else if (idle >= 14) {
            r.add("No learning activity in " + idle + " days.");
        } else {
            r.add("Last learning activity " + (idle == 0 ? "today" : idle + " day" + (idle == 1 ? "" : "s") + " ago")
                    + ".");
        }
        if (openCount > 1) {
            r.add(openCount + " open obligations in total.");
        }
        return r;
    }

    // S2077 reviewed: every user-supplied value is bound through a '?' JDBC parameter; only compile-time constant
    // SQL fragments (static column names, scope/filter clauses) are concatenated, never request input.
    @SuppressWarnings("java:S2077")
    Map<UUID, LocalDate> lastActivity(EmployeeScope scope, LocalDate ref) {
        List<Object> args = new ArrayList<>();
        String clause = clause(scope, args);
        args.add(Date.valueOf(ref));
        Map<UUID, LocalDate> map = new HashMap<>();
        jdbc.query(
                "select la.employee_id, max(coalesce(la.activity_date, cast(la.completion_at as date)))"
                        + " from learning_activities la join employees e on e.id = la.employee_id where " + clause
                        + " and coalesce(la.activity_date, cast(la.completion_at as date)) <= ? group by la.employee_id",
                rs -> {
                    LocalDate d = toLocal(rs.getDate(2));
                    if (d != null) {
                        map.put(rs.getObject(1, UUID.class), d);
                    }
                },
                args.toArray());
        return map;
    }

    // ---------------------------------------------------------------- voice brief

    /** A ~30 second spoken brief, one sentence per entry, written for the ear (no symbols, rounded numbers). */
    private List<String> brief(
            CurrentUser user,
            EmployeeScope scope,
            LocalDate ref,
            NextBestActionDto action,
            PulseDto pulse,
            Map<String, Long> levels,
            List<EmployeeRiskDto> risks) {
        List<String> out = new ArrayList<>();
        out.add("Here is your brief for " + ref.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + ", "
                + ref.getDayOfMonth() + " " + ref.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + ".");
        if (scope instanceof EmployeeScope.Nobody) {
            out.add("Your session is not linked to an employee record yet, so I have nothing personal to report.");
            return out;
        }
        long high = levels.getOrDefault("HIGH", 0L);
        long overdue = levels.getOrDefault("OVERDUE", 0L);
        String rate = pulse.complianceRate() == null
                ? null
                : pulse.complianceRate().setScale(0, RoundingMode.HALF_UP) + " percent";
        switch (user.role()) {
            case EMPLOYEE -> {
                if (risks.isEmpty()) {
                    out.add("You are on track. Nothing mandatory is due in the next " + HORIZON_DAYS + " days.");
                    out.add("It is a good moment to pick something you enjoy from the catalogue.");
                } else {
                    EmployeeRiskDto me = risks.getFirst();
                    RiskObligationDto d = me.driver();
                    out.add(
                            me.openObligations() == 1
                                    ? "You have one open obligation."
                                    : "You have " + me.openObligations() + " open obligations.");
                    out.add(
                            d.daysLeft() != null && d.daysLeft() < 0
                                    ? shortTitle(d.title()) + " is overdue. Finishing it makes you compliant again."
                                    : "The most urgent is " + shortTitle(d.title()) + ", due "
                                            + spoken(d.targetDate(), ref) + ".");
                }
            }
            case MANAGER, TRAINING, FINANCE -> {
                String who = user.role() == AppRole.MANAGER ? "your team" : "the company";
                if (rate != null) {
                    out.add("Compliance for " + who + " is " + rate + ", across "
                            + String.format(Locale.ENGLISH, "%,d", pulse.activeHeadcount()) + " active people.");
                }
                if (high > 0) {
                    out.add(high + (high == 1 ? " person is" : " people are")
                            + " likely to miss a deadline in the next " + HORIZON_DAYS + " days.");
                } else {
                    out.add("Nobody new looks likely to miss a deadline in the next " + HORIZON_DAYS + " days.");
                }
                if (overdue > 0) {
                    out.add(String.format(Locale.ENGLISH, "%,d", overdue)
                            + (overdue == 1 ? " person is" : " people are") + " already overdue.");
                }
                if (user.role() != AppRole.MANAGER && pulse.weakestBusinessUnit() != null) {
                    out.add(pulse.weakestBusinessUnit() + " has the lowest compliance rate.");
                }
            }
        }
        if (action.actionKind().equals("NUDGE")) {
            out.add("My suggestion: send the reminders now. Tap do it, and I will take care of it.");
        } else if (action.actionKind().equals("NAVIGATE") && action.actionLabel() != null) {
            out.add("My suggestion: " + action.actionLabel().toLowerCase(Locale.ENGLISH) + ". Tap do it to go there.");
        } else {
            out.add("Nothing needs your attention right now. Have a good day.");
        }
        return out;
    }

    private static String spoken(LocalDate date, LocalDate ref) {
        long days = ChronoUnit.DAYS.between(ref, date);
        if (days == 0) {
            return "today";
        }
        if (days == 1) {
            return "tomorrow";
        }
        if (days > 0 && days < 7) {
            return "on " + date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
        }
        return "on " + date.getDayOfMonth() + " " + date.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
    }

    // ---------------------------------------------------------------- next best action

    private NextBestActionDto nextAction(
            CurrentUser user, EmployeeScope scope, LocalDate ref, List<EmployeeRiskDto> risks, PulseDto pulse) {
        if (scope instanceof EmployeeScope.Nobody) {
            return new NextBestActionDto(
                    "Your session is not linked to an employee record yet.",
                    "Once your profile is matched, your next steps will appear here.",
                    "neutral",
                    "NONE",
                    null,
                    null,
                    "Open the assistant",
                    "/ai-assistant",
                    0);
        }
        List<EmployeeRiskDto> high =
                risks.stream().filter(r -> r.level().equals("HIGH")).toList();
        List<EmployeeRiskDto> overdue =
                risks.stream().filter(r -> r.level().equals("OVERDUE")).toList();
        switch (user.role()) {
            case EMPLOYEE -> {
                if (risks.isEmpty()) {
                    return new NextBestActionDto(
                            "You're on track. Nothing mandatory is due in the next " + HORIZON_DAYS + " days.",
                            "A good moment to pick a course you'd enjoy from the catalogue.",
                            "good",
                            "NAVIGATE",
                            "Browse the catalogue",
                            "/catalogue",
                            "Show my obligations",
                            "/compliance",
                            0);
                }
                EmployeeRiskDto me = risks.getFirst();
                RiskObligationDto d = me.driver();
                String headline = d.daysLeft() != null && d.daysLeft() < 0
                        ? "\"" + shortTitle(d.title()) + "\" is overdue. Finishing it makes you compliant again."
                        : "Finish \"" + shortTitle(d.title()) + "\" " + by(d.targetDate(), ref) + " to stay compliant.";
                return new NextBestActionDto(
                        headline,
                        String.join(" ", me.reasons().subList(1, me.reasons().size())),
                        me.level().equals("LOW") ? "neutral" : me.level().equals("MEDIUM") ? "warn" : "danger",
                        "NAVIGATE",
                        "Plan it now",
                        "/compliance",
                        "Show me why",
                        "#forecast",
                        1);
            }
            case MANAGER, TRAINING -> {
                String who = user.role() == AppRole.MANAGER ? "of your direct reports" : "people";
                if (high.isEmpty() && overdue.isEmpty()) {
                    return new NextBestActionDto(
                            "No one is likely to miss a deadline in the next " + HORIZON_DAYS + " days.",
                            risks.isEmpty()
                                    ? "Every open obligation is comfortably on track."
                                    : risks.size() + " " + who + " have work in progress; none look at risk.",
                            "good",
                            "NONE",
                            null,
                            null,
                            "Show the forecast",
                            "#forecast",
                            0);
                }
                LocalDate soonest = high.stream()
                        .map(r -> r.driver().targetDate())
                        .filter(java.util.Objects::nonNull)
                        .min(Comparator.naturalOrder())
                        .orElse(null);
                String topTitle = mostCommonTitle(high.isEmpty() ? overdue : high);
                String headline;
                if (!high.isEmpty()) {
                    String people = user.role() == AppRole.MANAGER
                            ? high.size() + " of your direct report" + (high.size() == 1 ? "" : "s")
                            : high.size() + (high.size() == 1 ? " person" : " people");
                    headline = people + " will likely miss " + topTitle
                            + (soonest == null ? "" : " " + by(soonest, ref)) + ".";
                } else {
                    headline = overdue.size() + " " + (overdue.size() == 1 ? "person is" : who + " are")
                            + " already overdue, mostly on " + topTitle + ".";
                }
                String detail = high.isEmpty()
                        ? "Nobody else looks likely to slip. Follow up on the overdue ones first."
                        : "None of them has started, and a reminder today still leaves time to finish."
                                + (overdue.isEmpty()
                                        ? ""
                                        : " " + String.format(Locale.ENGLISH, "%,d", overdue.size())
                                                + " more are already overdue.");
                if (!high.isEmpty()
                        && high.stream()
                                .anyMatch(r -> r.driver().progressPercent() != null
                                        && r.driver().progressPercent().signum() > 0)) {
                    detail = "Most are behind pace, and a reminder today still leaves time to finish."
                            + (overdue.isEmpty()
                                    ? ""
                                    : " " + String.format(Locale.ENGLISH, "%,d", overdue.size())
                                            + " more are already overdue.");
                }
                return new NextBestActionDto(
                        headline,
                        detail,
                        high.isEmpty() ? "danger" : "warn",
                        high.isEmpty() ? "NAVIGATE" : "NUDGE",
                        high.isEmpty()
                                ? "Open compliance"
                                : "Remind "
                                        + (high.size() == 1
                                                ? "them"
                                                : high.size() == 2 ? "both" : "all " + high.size()),
                        high.isEmpty() ? "/compliance" : null,
                        "Show me who",
                        "#forecast",
                        high.isEmpty() ? overdue.size() : high.size());
            }
            case FINANCE -> {
                String rate = pulse.complianceRate() == null
                        ? "N/A"
                        : pulse.complianceRate().setScale(0, RoundingMode.HALF_UP) + "%";
                String headline = "Compliance is " + rate + " across "
                        + String.format(Locale.ENGLISH, "%,d", pulse.activeHeadcount()) + " active people"
                        + (high.isEmpty()
                                ? "."
                                : ", and " + high.size() + " more could slip within " + HORIZON_DAYS + " days.");
                String detail = pulse.weakestBusinessUnit() == null
                        ? "Every business unit is within range."
                        : pulse.weakestBusinessUnit() + " has the lowest rate ("
                                + pulse.weakestBusinessUnitRate().setScale(0, RoundingMode.HALF_UP)
                                + "%). Training owns the follow-up.";
                return new NextBestActionDto(
                        headline,
                        detail,
                        high.isEmpty() ? "neutral" : "warn",
                        "NAVIGATE",
                        "Open the KPI view",
                        "/dashboard",
                        "Show me the forecast",
                        "#forecast",
                        high.size());
            }
        }
        throw new IllegalStateException("Unhandled role " + user.role());
    }

    private PulseDto pulse(CurrentUser user, EmployeeScope scope) {
        if (scope instanceof EmployeeScope.Nobody) {
            return new PulseDto(0, null, 0, 0, 0, BigDecimal.ZERO, null, null, null);
        }
        KpiOverviewDto k = kpis.overview(user, null);
        Map<String, Long> s = k.employeesByState();
        String weakest = null;
        BigDecimal weakestRate = null;
        if (user.role() == AppRole.TRAINING || user.role() == AppRole.FINANCE) {
            for (BusinessUnitKpiDto bu : kpis.byBusinessUnit().rows()) {
                if (bu.unknown()
                        || bu.headcount() < 3
                        || bu.employeeComplianceRate().value() == null) {
                    continue;
                }
                if (weakestRate == null || bu.employeeComplianceRate().value().compareTo(weakestRate) < 0) {
                    weakestRate = bu.employeeComplianceRate().value();
                    weakest = bu.businessUnitName();
                }
            }
        }
        return new PulseDto(
                k.activeHeadcount(),
                k.employeeComplianceRate().value(),
                s.getOrDefault("COMPLIANT", 0L),
                s.getOrDefault("AT_RISK", 0L),
                s.getOrDefault("NON_COMPLIANT", 0L),
                k.observedHours(),
                k.averageHours(),
                weakest,
                weakestRate);
    }

    /** Keeps the latest recommendation per audience and scope in ai_recommendations (only when it changes). */
    private void remember(CurrentUser user, EmployeeScope scope, NextBestActionDto action) {
        if (scope instanceof EmployeeScope.Nobody) {
            return;
        }
        String scopeType = switch (scope) {
            case EmployeeScope.Self ignored -> "EMPLOYEE";
            case EmployeeScope.Team ignored -> "TEAM";
            default -> "COMPANY";
        };
        String scopeKey = switch (scope) {
            case EmployeeScope.Self self -> self.employeeId().toString();
            case EmployeeScope.Team team -> team.managerId().toString();
            default -> "ORGANIZATION";
        };
        String text = cut(action.headline() + " " + action.detail(), 4000);
        List<String> last = jdbc.queryForList(
                "select recommendation_text from ai_recommendations where audience_role = ? and scope_type = ?"
                        + " and scope_key = ? order by created_at desc limit 1",
                String.class,
                user.role().name(),
                scopeType,
                scopeKey);
        if (!last.isEmpty() && last.getFirst().equals(text)) {
            return;
        }
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("source", "FORESIGHT");
        evidence.put("affectedEmployees", action.affectedEmployees());
        evidence.put("referenceDate", parameters.referenceDate().toString());
        jdbc.update(
                """
                insert into ai_recommendations (id, interaction_id, audience_role, scope_type, scope_key, recommendation_text,
                    evidence_refs, created_at, updated_at, created_by, updated_by)
                values (gen_random_uuid(), null, ?, ?, ?, ?, cast(? as jsonb), now(), now(), ?, ?)
                """,
                user.role().name(),
                scopeType,
                scopeKey,
                text,
                mapper.writeValueAsString(evidence),
                user.email(),
                user.email());
    }

    // ---------------------------------------------------------------- helpers

    static String clause(EmployeeScope scope, List<Object> args) {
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

    private static String label(EmployeeScope scope) {
        return switch (scope) {
            case EmployeeScope.All ignored -> "ORGANIZATION";
            case EmployeeScope.Self ignored -> "SELF";
            case EmployeeScope.Team ignored -> "TEAM";
            case EmployeeScope.Nobody ignored -> "NONE";
        };
    }

    private static int levelRank(EmployeeRiskDto r) {
        return switch (r.level()) {
            case "HIGH" -> 0;
            case "OVERDUE" -> 1;
            case "MEDIUM" -> 2;
            default -> 3;
        };
    }

    private static String mostCommonTitle(List<EmployeeRiskDto> list) {
        Map<String, Long> counts = new LinkedHashMap<>();
        list.forEach(r -> counts.merge(shortTitle(r.driver().title()), 1L, Long::sum));
        return counts.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(e -> "\"" + e.getKey() + "\"")
                .orElse("a deadline");
    }

    /** Bilingual catalogue titles read "French / English": keep the English half for the headline. */
    static String shortTitle(String title) {
        int slash = title.lastIndexOf(" / ");
        return slash > 0 && slash + 3 < title.length()
                ? title.substring(slash + 3).strip()
                : title;
    }

    private static String by(LocalDate date, LocalDate ref) {
        long days = ChronoUnit.DAYS.between(ref, date);
        if (days == 0) {
            return "today";
        }
        if (days > 0 && days < 7) {
            return "by " + date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
        }
        return "by " + date.getDayOfMonth() + " " + date.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
    }

    private static String sourceLabel(String sources) {
        if (sources == null) {
            return "Obligation";
        }
        if (sources.contains(ComplianceEngineService.SOURCE_PIFOR)) {
            return "PIFOR";
        }
        if (sources.contains(ComplianceEngineService.SOURCE_CERTIFICATION) || sources.equals("CERTIFICATION")) {
            return "Certification";
        }
        if (sources.contains(ComplianceEngineService.SOURCE_ASSIGNMENT)) {
            return "Mandatory assignment";
        }
        return "Obligation";
    }

    private static LocalDate toLocal(Date d) {
        return d == null ? null : d.toLocalDate();
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
