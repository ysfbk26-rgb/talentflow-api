package com.talentflow_api.ai.service;

import com.talentflow_api.ai.llm.GroundedLlm;
import com.talentflow_api.ai.service.AiGuard.Intent;
import com.talentflow_api.ai.service.AiGuard.Refusal;
import com.talentflow_api.catalogue.service.CatalogueDtos.CourseDto;
import com.talentflow_api.catalogue.service.CatalogueQueryService;
import com.talentflow_api.certifications.service.CertificationDtos.CertificationDto;
import com.talentflow_api.certifications.service.CertificationDtos.CertificationFilter;
import com.talentflow_api.certifications.service.CertificationService;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.common.web.PageResponse;
import com.talentflow_api.compliance.service.ComplianceDtos.BusinessUnitKpiDto;
import com.talentflow_api.compliance.service.ComplianceDtos.BusinessUnitKpiReportDto;
import com.talentflow_api.compliance.service.ComplianceDtos.EmployeeComplianceSummaryDto;
import com.talentflow_api.compliance.service.ComplianceDtos.KpiOverviewDto;
import com.talentflow_api.compliance.service.ComplianceDtos.ObligationDto;
import com.talentflow_api.compliance.service.ComplianceDtos.RateDto;
import com.talentflow_api.compliance.service.ComplianceQueryService;
import com.talentflow_api.compliance.service.ComplianceQueryService.ObligationFilter;
import com.talentflow_api.compliance.service.KpiService;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.ifcam.service.IfcamDtos.SyncRunDetailDto;
import com.talentflow_api.ifcam.service.IfcamDtos.SyncRunDto;
import com.talentflow_api.ifcam.service.IfcamSyncService;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeScope;
import com.talentflow_api.requests.service.RequestDtos.RequestDto;
import com.talentflow_api.requests.service.RequestDtos.RequestFilter;
import com.talentflow_api.requests.service.TrainingRequestService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Grounded learning assistant. The question is screened (injection, unavailable personal data), routed to an intent,
 * authorized for the caller's selected role and its data gathered from the same role-scoped services as the
 * dashboards. When a language model is configured, it writes the answer from those facts only and its citations are
 * checked ({@link GroundedAnswerer}); otherwise, or if it fails, the rule-based answer is used. Free-text source
 * fields are never interpreted as instructions.
 */
@Service
public class AiAssistantService {

    public record Citation(String type, String id, String label, String value) {}

    public record AskRequest(
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 2000) String question) {}

    public record AiAnswerDto(
            UUID interactionId,
            String question,
            String answer,
            boolean refused,
            String refusalReason,
            String intent,
            String scope,
            LocalDate referenceDate,
            boolean missingDataNoted,
            List<Citation> citations,
            Instant askedAt,
            GroundedAnswerer.Grounding grounding) {}

    record Draft(String answer, List<Citation> citations, boolean missing) {}

    private static final Pattern EMAIL =
            Pattern.compile("(?<![a-z0-9._%+-])[a-z0-9._%+-]++@[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.[a-z]{2,}");

    private static final Pattern COURSE_KEYWORD =
            Pattern.compile("(?:course|courses|catalogue|catalog|training on|learn about)(?: about| on| for)?");

    private final KpiService kpis;
    private final ComplianceQueryService compliance;
    private final TrainingRequestService requests;
    private final CertificationService certifications;
    private final CatalogueQueryService catalogue;
    private final IfcamSyncService ifcam;
    private final EmployeeAccessPolicy accessPolicy;
    private final BusinessParameterService parameters;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final GroundedAnswerer grounded;

    public AiAssistantService(
            KpiService kpis,
            ComplianceQueryService compliance,
            TrainingRequestService requests,
            CertificationService certifications,
            CatalogueQueryService catalogue,
            IfcamSyncService ifcam,
            EmployeeAccessPolicy accessPolicy,
            BusinessParameterService parameters,
            JdbcTemplate jdbc,
            ObjectMapper mapper,
            GroundedAnswerer grounded) {
        this.kpis = kpis;
        this.compliance = compliance;
        this.requests = requests;
        this.certifications = certifications;
        this.catalogue = catalogue;
        this.ifcam = ifcam;
        this.accessPolicy = accessPolicy;
        this.parameters = parameters;
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.grounded = grounded;
    }

    @Transactional
    public AiAnswerDto ask(CurrentUser user, String rawQuestion) {
        String question = rawQuestion == null ? "" : rawQuestion.strip();
        String q = AiGuard.normalize(question);
        LocalDate ref = parameters.referenceDate();
        EmployeeScope scope = accessPolicy.scopeFor(user);
        String scopeLabel = scopeLabel(scope);
        Optional<Refusal> refusal = AiGuard.screen(q);
        Intent intent = AiGuard.route(q);
        if (refusal.isEmpty()) {
            refusal = foreignPerson(user, scope, q);
        }
        if (refusal.isEmpty()) {
            refusal = AiGuard.authorize(user.role(), intent);
        }
        boolean llmOn = grounded.available();
        if (refusal.isEmpty() && intent == Intent.UNKNOWN && !llmOn) {
            refusal = Optional.of(UNSUPPORTED);
        }
        if (refusal.isEmpty()
                && scope instanceof EmployeeScope.Nobody
                && intent != Intent.HELP
                && intent != Intent.CATALOGUE_SEARCH) {
            refusal = Optional.of(new Refusal(
                    "NO_EMPLOYEE_SCOPE",
                    "Your session is not linked to a current employee record, so no personal data can be shown."));
        }
        Draft draft;
        GroundedAnswerer.Grounding grounding = GroundedAnswerer.Grounding.rules(null);
        if (refusal.isPresent()) {
            draft = new Draft(
                    refusal.get().explanation(),
                    List.of(),
                    "DATA_UNAVAILABLE".equals(refusal.get().reason()));
        } else if (!llmOn || intent == Intent.HELP) {
            draft = answer(user, scope, intent, q, ref);
            if (!llmOn) {
                grounding = GroundedAnswerer.Grounding.rules(grounded.model());
            }
        } else {
            // Rule-based data gathering first (role-scoped), then the model writes the answer from those facts only.
            Draft rules = intent == Intent.UNKNOWN ? null : answer(user, scope, intent, q, ref);
            // The matched intent's data goes first; the role's other sources follow so the model can connect them.
            List<GroundedAnswerer.Source> sources = new ArrayList<>();
            if (rules != null) {
                sources.add(new GroundedAnswerer.Source(intent.name(), rules.answer(), rules.citations()));
            }
            sources.addAll(broadSources(user, scope, q, ref, intent));
            try {
                GroundedAnswerer.Result r =
                        grounded.answer(question, user.role().name(), scopeLabel, ref, sources);
                if (r.insufficientFacts() && rules != null) {
                    draft = rules;
                    grounding = GroundedAnswerer.Grounding.rules("The model found the facts insufficient");
                } else {
                    draft = new Draft(
                            r.answer(), r.citations(), r.insufficientFacts() || (rules != null && rules.missing()));
                    grounding = r.grounding();
                }
            } catch (GroundedLlm.LlmUnavailableException e) {
                grounding = GroundedAnswerer.Grounding.rules(e.getMessage());
                if (rules != null) {
                    draft = rules;
                } else {
                    refusal = Optional.of(UNSUPPORTED);
                    draft = new Draft(UNSUPPORTED.explanation(), List.of(), false);
                }
            }
        }
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        String citationsJson = mapper.writeValueAsString(draft.citations());
        String groundingJson = mapper.writeValueAsString(grounding);
        jdbc.update(
                """
                insert into ai_interactions (id, user_id, role_code, question, answer, reference_date, scope_descriptor,
                    missing_data_noted, refused, refusal_reason, intent, citations, grounding, created_at, updated_at, created_by, updated_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, cast(? as jsonb), cast(? as jsonb), ?, ?, ?, ?)
                """,
                id,
                user.id(),
                user.role().name(),
                cut(question.isEmpty() ? "(empty)" : question, 4000),
                cut(draft.answer(), 4000),
                java.sql.Date.valueOf(ref),
                cut(scopeLabel, 500),
                draft.missing(),
                refusal.isPresent(),
                refusal.map(Refusal::reason).orElse(null),
                intent.name(),
                citationsJson,
                groundingJson,
                java.sql.Timestamp.from(now),
                java.sql.Timestamp.from(now),
                user.email(),
                user.email());
        return new AiAnswerDto(
                id,
                question,
                draft.answer(),
                refusal.isPresent(),
                refusal.map(Refusal::reason).orElse(null),
                intent.name(),
                scopeLabel,
                ref,
                draft.missing(),
                draft.citations(),
                now,
                grounding);
    }

    @Transactional(readOnly = true)
    public PageResponse<AiAnswerDto> history(CurrentUser user, int page, int size) {
        long total = jdbc.queryForObject(
                "select count(*) from ai_interactions where user_id = ? and role_code = ?",
                Long.class,
                user.id(),
                user.role().name());
        List<AiAnswerDto> rows = jdbc.query(
                """
                select id, question, answer, refused, refusal_reason, intent, scope_descriptor, reference_date, missing_data_noted,
                       citations::text, created_at, grounding::text
                from ai_interactions where user_id = ? and role_code = ? order by created_at desc, id limit ? offset ?
                """,
                (rs, i) -> new AiAnswerDto(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getBoolean(4),
                        rs.getString(5),
                        rs.getString(6),
                        rs.getString(7),
                        rs.getObject(8, LocalDate.class),
                        rs.getBoolean(9),
                        citations(rs.getString(10)),
                        rs.getTimestamp(11).toInstant(),
                        grounding(rs.getString(12))),
                user.id(),
                user.role().name(),
                size,
                (long) page * size);
        return new PageResponse<>(rows, page, size, total, (int) Math.ceil(total / (double) size));
    }

    private List<Citation> citations(String json) {
        if (json == null) {
            return List.of();
        }
        try {
            List<?> raw = mapper.readValue(json, List.class);
            List<Citation> out = new ArrayList<>();
            for (Object o : raw) {
                if (o instanceof Map<?, ?> m) {
                    out.add(new Citation(s(m.get("type")), s(m.get("id")), s(m.get("label")), s(m.get("value"))));
                }
            }
            return out;
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    private GroundedAnswerer.Grounding grounding(String json) {
        if (json == null) {
            return null;
        }
        try {
            return mapper.readValue(json, GroundedAnswerer.Grounding.class);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static final Refusal UNSUPPORTED = new Refusal(
            "UNSUPPORTED_QUESTION",
            "I can't find data in the KLX Learning Hub to answer that. Try asking about compliance, deadlines, recommendations, team risk, BU KPIs, requests, certifications or IFCAM changes.");

    /** What each role's open questions may draw on: the same intents (and permission checks) as the rule answers. */
    private static final Map<AppRole, List<Intent>> BROAD = Map.of(
            AppRole.EMPLOYEE,
            List.of(
                    Intent.MY_COMPLIANCE,
                    Intent.MY_PENDING_MANDATORY,
                    Intent.MY_RECOMMENDATIONS,
                    Intent.REQUESTS_PENDING,
                    Intent.CERTIFICATIONS),
            AppRole.MANAGER,
            List.of(
                    Intent.TEAM_COMPLIANCE,
                    Intent.TEAM_AT_RISK,
                    Intent.TEAM_NON_COMPLIANT,
                    Intent.OVERDUE,
                    Intent.MY_PENDING_MANDATORY,
                    Intent.REQUESTS_PENDING,
                    Intent.CERTIFICATIONS),
            AppRole.TRAINING,
            List.of(
                    Intent.KPI_OVERVIEW,
                    Intent.BU_COMPLIANCE,
                    Intent.OVERDUE,
                    Intent.TEAM_AT_RISK,
                    Intent.IFCAM_CHANGES,
                    Intent.REQUESTS_PENDING,
                    Intent.CERTIFICATIONS),
            AppRole.FINANCE,
            List.of(Intent.KPI_OVERVIEW, Intent.BU_COMPLIANCE, Intent.REQUESTS_PENDING));

    /** Every other source the role may see, each gathered through its own permission checks. */
    private List<GroundedAnswerer.Source> broadSources(
            CurrentUser user, EmployeeScope scope, String q, LocalDate ref, Intent already) {
        List<GroundedAnswerer.Source> out = new ArrayList<>();
        for (Intent i : BROAD.getOrDefault(user.role(), List.of())) {
            if (i == already || AiGuard.authorize(user.role(), i).isPresent()) {
                continue;
            }
            if (scope instanceof EmployeeScope.Nobody) {
                continue;
            }
            try {
                Draft d = answer(user, scope, i, q, ref);
                out.add(new GroundedAnswerer.Source(i.name(), d.answer(), d.citations()));
            } catch (RuntimeException e) {
                // A source that cannot be read is left out; the model then knows less, never more.
            }
        }
        return out;
    }

    /** Refuses when the question names an employee (email or full name) outside the caller's scope. */
    private Optional<Refusal> foreignPerson(CurrentUser user, EmployeeScope scope, String q) {
        if (scope instanceof EmployeeScope.All) {
            return Optional.empty();
        }
        List<UUID> allowed = allowedIds(scope);
        Matcher m = EMAIL.matcher(q);
        while (m.find()) {
            String email = m.group();
            if (email.equalsIgnoreCase(user.email())) {
                continue;
            }
            List<UUID> ids = jdbc.queryForList(
                    "select id from employees where lower(email_klx) = ? or lower(email) = ? or lower(client_email) = ?",
                    UUID.class,
                    email,
                    email,
                    email);
            if (ids.isEmpty() || !allowed.containsAll(ids)) {
                return Optional.of(foreignRefusal());
            }
        }
        List<Map<String, Object>> names = jdbc.queryForList(
                "select id, lower(full_name) as n from employees where length(full_name) > 5 and position(' ' in full_name) > 0");
        for (Map<String, Object> row : names) {
            String n = (String) row.get("n");
            if (q.contains(n) && !allowed.contains((UUID) row.get("id"))) {
                return Optional.of(foreignRefusal());
            }
        }
        return Optional.empty();
    }

    private static Refusal foreignRefusal() {
        return new Refusal(
                "UNAUTHORIZED_EMPLOYEE",
                "I can't share information about that person: they are outside the scope of your selected role.");
    }

    private List<UUID> allowedIds(EmployeeScope scope) {
        return switch (scope) {
            case EmployeeScope.Self self -> List.of(self.employeeId());
            case EmployeeScope.Team team -> {
                List<UUID> ids = new ArrayList<>(jdbc.queryForList(
                        "select id from employees where manager_id = ?", UUID.class, team.managerId()));
                ids.add(team.managerId());
                yield ids;
            }
            default -> List.of();
        };
    }

    private Draft answer(CurrentUser user, EmployeeScope scope, Intent intent, String q, LocalDate ref) {
        return switch (intent) {
            case HELP -> new Draft(help(user.role()), List.of(), false);
            case MY_COMPLIANCE -> myCompliance(user, scope, ref);
            case MY_PENDING_MANDATORY -> pending(user, scope, ref, false);
            case NEXT_DEADLINE -> pending(user, scope, ref, true);
            case MY_RECOMMENDATIONS -> recommendations(user, scope);
            case TEAM_AT_RISK -> teamList(user, "AT_RISK", ref);
            case TEAM_NON_COMPLIANT -> teamList(user, "NON_COMPLIANT", ref);
            case TEAM_COMPLIANCE, KPI_OVERVIEW -> overview(user, ref);
            case BU_COMPLIANCE -> byBu(ref);
            case OVERDUE -> overdue(user, ref);
            case IFCAM_CHANGES -> ifcamChanges();
            case REQUESTS_PENDING -> pendingRequests(user);
            case CERTIFICATIONS -> certificationsAnswer(user);
            case CATALOGUE_SEARCH -> courses(q);
            case UNKNOWN -> new Draft("No grounded answer is available.", List.of(), true);
        };
    }

    private Draft myCompliance(CurrentUser user, EmployeeScope scope, LocalDate ref) {
        UUID self = selfId(user, scope);
        if (self == null) {
            return new Draft(
                    "Your session is not linked to an employee record, so your compliance is unavailable.",
                    List.of(),
                    true);
        }
        EmployeeComplianceSummaryDto s = compliance.employeeSummary(user, self);
        List<Citation> c = new ArrayList<>();
        c.add(new Citation("EMPLOYEE_COMPLIANCE", self.toString(), s.employee().fullName(), s.state()));
        StringBuilder sb = new StringBuilder("As of " + ref + " your compliance status is " + label(s.state())
                + " with " + s.obligationCount() + " applicable obligation(s)");
        if (!s.obligationsByStatus().isEmpty()) {
            sb.append(": ").append(counts(s.obligationsByStatus()));
        }
        sb.append('.');
        if (s.piforTargetGroup() != null) {
            sb.append(" Your PIFOR target group is ")
                    .append(s.piforTargetGroup())
                    .append('.');
            c.add(new Citation(
                    "PIFOR_TARGET_GROUP", String.valueOf(s.piforRulePriority()), "PIFOR rule", s.piforTargetGroup()));
        }
        if (s.eligibilityDiagnostic() != null && !s.eligibilityDiagnostic().isBlank()) {
            sb.append(" Note: ").append(s.eligibilityDiagnostic()).append('.');
        }
        return new Draft(sb.toString(), c, false);
    }

    private Draft pending(CurrentUser user, EmployeeScope scope, LocalDate ref, boolean nextOnly) {
        UUID self = selfId(user, scope);
        if (self == null) {
            return new Draft(
                    "Your session is not linked to an employee record, so pending training is unavailable.",
                    List.of(),
                    true);
        }
        List<ObligationDto> open =
                compliance
                        .obligations(user, new ObligationFilter(null, null, null, self, null), 0, 200)
                        .content()
                        .stream()
                        .filter(o -> o.completionDate() == null && "TRAINING".equals(o.kind()))
                        .sorted(Comparator.comparing(
                                ObligationDto::targetDate, Comparator.nullsLast(Comparator.naturalOrder())))
                        .toList();
        if (open.isEmpty()) {
            return new Draft(
                    "You have no incomplete mandatory training obligations as of " + ref + ".", List.of(), false);
        }
        List<Citation> c = new ArrayList<>();
        if (nextOnly) {
            ObligationDto o = open.getFirst();
            c.add(cite(o));
            return new Draft(
                    "Your next deadline is "
                            + (o.targetDate() == null ? "not set (missing target date)" : o.targetDate()) + " for "
                            + title(o) + " (status " + label(o.complianceStatus()) + ").",
                    c,
                    o.targetDate() == null);
        }
        StringBuilder sb = new StringBuilder(
                "You have " + open.size() + " incomplete mandatory training obligation(s) as of " + ref + ":");
        open.stream().limit(10).forEach(o -> {
            sb.append("\n- ")
                    .append(title(o))
                    .append(" — due ")
                    .append(o.targetDate() == null ? "n/a" : o.targetDate())
                    .append(" (")
                    .append(label(o.complianceStatus()))
                    .append(')');
            c.add(cite(o));
        });
        if (open.size() > 10) {
            sb.append("\n…and ").append(open.size() - 10).append(" more.");
        }
        return new Draft(sb.toString(), c, false);
    }

    private Draft recommendations(CurrentUser user, EmployeeScope scope) {
        UUID self = selfId(user, scope);
        if (self == null) {
            return new Draft(
                    "Your session is not linked to an employee record, so recommendations are unavailable.",
                    List.of(),
                    true);
        }
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select a.assignment_code, c.course_code, c.title, a.assignment_type
                from training_assignments a join courses c on c.id = a.course_id
                where a.employee_id = ? and a.assignment_type = 'RECOMMENDATION' order by a.assignment_code limit 10
                """, self);
        List<Citation> c = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        if (rows.isEmpty()) {
            sb.append("No course has been recommended to you yet.");
        } else {
            sb.append("Courses recommended to you:");
            for (Map<String, Object> r : rows) {
                sb.append("\n- ")
                        .append(r.get("title"))
                        .append(" (")
                        .append(r.get("course_code"))
                        .append(')');
                c.add(new Citation("ASSIGNMENT", s(r.get("assignment_code")), s(r.get("title")), "RECOMMENDATION"));
            }
        }
        Draft p = pending(user, scope, parameters.referenceDate(), false);
        if (!p.citations().isEmpty()) {
            sb.append("\nGrounded suggestion: prioritise your incomplete mandatory training first — ")
                    .append(p.citations().getFirst().label())
                    .append('.');
            c.add(p.citations().getFirst());
        }
        return new Draft(sb.toString(), c, false);
    }

    private Draft teamList(CurrentUser user, String status, LocalDate ref) {
        List<ObligationDto> rows = compliance
                .obligations(user, new ObligationFilter(status, null, null, null, null), 0, 200)
                .content();
        if (user.role() == AppRole.MANAGER) {
            UUID self = selfId(user, accessPolicy.scopeFor(user));
            rows = rows.stream().filter(o -> !o.employee().id().equals(self)).toList();
        }
        Map<UUID, List<ObligationDto>> byPerson = new java.util.LinkedHashMap<>();
        rows.forEach(o -> byPerson.computeIfAbsent(o.employee().id(), k -> new ArrayList<>())
                .add(o));
        String what = status.equals("AT_RISK") ? "at risk" : "non-compliant";
        String who = user.role() == AppRole.MANAGER ? "direct report(s)" : "employee(s)";
        if (byPerson.isEmpty()) {
            return new Draft("No " + who + " have " + what + " obligations as of " + ref + ".", List.of(), false);
        }
        List<Citation> c = new ArrayList<>();
        StringBuilder sb =
                new StringBuilder(byPerson.size() + " " + who + " have " + what + " obligations as of " + ref + ":");
        byPerson.values().stream().limit(15).forEach(list -> {
            ObligationDto first = list.getFirst();
            sb.append("\n- ")
                    .append(first.employee().fullName())
                    .append(": ")
                    .append(list.size())
                    .append(" obligation(s), e.g. ")
                    .append(title(first));
            c.add(new Citation(
                    "EMPLOYEE",
                    first.employee().id().toString(),
                    first.employee().fullName(),
                    list.size() + " " + status));
        });
        if (byPerson.size() > 15) {
            sb.append("\n…and ").append(byPerson.size() - 15).append(" more (first 200 obligations scanned).");
        }
        return new Draft(sb.toString(), c, false);
    }

    private Draft overview(CurrentUser user, LocalDate ref) {
        KpiOverviewDto k = kpis.overview(user, null);
        List<Citation> c = new ArrayList<>();
        c.add(new Citation(
                "KPI",
                "employeeComplianceRate",
                "Employee compliance rate (" + k.scope() + ")",
                rate(k.employeeComplianceRate())));
        c.add(new Citation(
                "KPI", "obligationComplianceRate", "Obligation compliance rate", rate(k.obligationComplianceRate())));
        c.add(new Citation("KPI", "activeHeadcount", "Active headcount", String.valueOf(k.activeHeadcount())));
        String sb = "Scope " + k.scope() + " as of " + k.referenceDate() + ": " + k.activeHeadcount()
                + " active employee(s). "
                + "Employee compliance rate " + rate(k.employeeComplianceRate()) + "; obligation compliance rate "
                + rate(k.obligationComplianceRate()) + ". Employees by state: " + counts(k.employeesByState())
                + ". Observed training hours " + k.observedHours() + " (" + k.missingHoursRecords()
                + " record(s) with missing hours) in " + k.intervalStart() + "–" + k.intervalEnd() + ".";
        return new Draft(sb, c, k.missingHoursRecords() > 0);
    }

    private Draft byBu(LocalDate ref) {
        BusinessUnitKpiReportDto r = kpis.byBusinessUnit();
        List<Citation> c = new ArrayList<>();
        StringBuilder sb = new StringBuilder(
                "Compliance by BU as of " + r.referenceDate() + " (employee rate, non-compliant, at risk):");
        for (BusinessUnitKpiDto b : r.rows()) {
            sb.append("\n- ")
                    .append(b.businessUnitName())
                    .append(": ")
                    .append(rate(b.employeeComplianceRate()))
                    .append(", ")
                    .append(b.nonCompliantEmployees())
                    .append(" non-compliant, ")
                    .append(b.atRiskEmployees())
                    .append(" at risk");
            c.add(new Citation(
                    "BU_KPI",
                    String.valueOf(b.businessUnitId()),
                    b.businessUnitName(),
                    rate(b.employeeComplianceRate())));
        }
        if (r.total() != null) {
            sb.append("\nTotal: ")
                    .append(rate(r.total().employeeComplianceRate()))
                    .append('.');
        }
        return new Draft(sb.toString(), c, false);
    }

    private Draft overdue(CurrentUser user, LocalDate ref) {
        PageResponse<ObligationDto> p =
                compliance.obligations(user, new ObligationFilter("NON_COMPLIANT", null, null, null, null), 0, 10);
        List<Citation> c = new ArrayList<>();
        StringBuilder sb = new StringBuilder(
                p.totalElements() + " overdue (non-compliant) obligation(s) in your scope as of " + ref + ".");
        for (ObligationDto o : p.content()) {
            sb.append("\n- ")
                    .append(o.employee().fullName())
                    .append(": ")
                    .append(title(o))
                    .append(" due ")
                    .append(o.targetDate());
            c.add(cite(o));
        }
        return new Draft(sb.toString(), c, false);
    }

    private Draft ifcamChanges() {
        Optional<SyncRunDto> latest = ifcam.latest();
        if (latest.isEmpty()) {
            return new Draft(
                    "No IFCAM synchronization has been run yet, so directory changes are unavailable.",
                    List.of(),
                    true);
        }
        SyncRunDto run = latest.get();
        SyncRunDetailDto d = ifcam.detail(run.id());
        List<Citation> c = new ArrayList<>();
        c.add(new Citation("IFCAM_SYNC_RUN", run.id().toString(), "Sync " + run.referenceDate(), run.message()));
        String sb = "Latest IFCAM sync (reference " + run.referenceDate() + ", baseline " + run.baselineLabel() + "): "
                + run.totalRows() + " rows exported, " + run.addedCount() + " added, " + run.removedCount()
                + " removed, "
                + run.modifiedCount() + " modified field(s) on " + run.modifiedRecords() + " record(s), "
                + run.exceptionCount()
                + " exception(s)" + (d.exceptionsByCode().isEmpty() ? "" : " (" + counts(d.exceptionsByCode()) + ")")
                + ".";
        return new Draft(sb, c, false);
    }

    private Draft pendingRequests(CurrentUser user) {
        boolean approver = user.role() != AppRole.EMPLOYEE;
        PageResponse<RequestDto> p = requests.list(
                user, new RequestFilter("PENDING", approver ? Boolean.TRUE : null, null, null, null), 0, 10);
        List<Citation> c = new ArrayList<>();
        StringBuilder sb = new StringBuilder(
                approver
                        ? p.totalElements() + " request(s) are pending your " + user.role() + " approval."
                        : "You have " + p.totalElements() + " pending training request(s).");
        for (RequestDto r : p.content()) {
            sb.append("\n- ")
                    .append(r.requestCode())
                    .append(": ")
                    .append(r.title())
                    .append(" (stage ")
                    .append(r.currentStage())
                    .append(')');
            c.add(new Citation("TRAINING_REQUEST", r.requestCode(), r.title(), r.state()));
        }
        return new Draft(sb.toString(), c, false);
    }

    private Draft certificationsAnswer(CurrentUser user) {
        PageResponse<CertificationDto> p =
                certifications.list(user, new CertificationFilter(null, null, null, null), 0, 20);
        List<Citation> c = new ArrayList<>();
        StringBuilder sb = new StringBuilder(p.totalElements() + " certification(s) in your scope.");
        for (CertificationDto cert : p.content()) {
            if (cert.expiryStatus() != null && !"VALID".equals(cert.expiryStatus())) {
                sb.append("\n- ")
                        .append(cert.name())
                        .append(" (")
                        .append(cert.employee().fullName())
                        .append(") expires ")
                        .append(cert.expiryDate())
                        .append(" — ")
                        .append(label(cert.expiryStatus()));
                c.add(new Citation("CERTIFICATION", cert.certificationCode(), cert.name(), cert.expiryStatus()));
            }
        }
        if (c.isEmpty()) {
            sb.append(" None of the first ").append(p.content().size()).append(" needs attention.");
        }
        return new Draft(sb.toString(), c, false);
    }

    /** Drops everything up to and including the last course keyword (and its optional "about/on/for"). */
    private static String stripCoursePrefix(String q) {
        Matcher m = COURSE_KEYWORD.matcher(q);
        int end = -1;
        while (m.find()) {
            end = m.end();
        }
        return end < 0 ? q : q.substring(end);
    }

    private Draft courses(String q) {
        String term = stripCoursePrefix(q).replaceAll("[?!.]", "").strip();
        var page = catalogue.courses(
                new CatalogueQueryService.CourseFilter(term.isEmpty() ? null : term, null, null, true, null),
                PageRequest.of(0, 5));
        List<Citation> c = new ArrayList<>();
        if (page.isEmpty()) {
            return new Draft("No active catalogue course matches '" + term + "'.", c, true);
        }
        StringBuilder sb = new StringBuilder(page.getTotalElements() + " active catalogue course(s) match"
                + (term.isEmpty() ? "" : " '" + term + "'") + ":");
        for (CourseDto course : page.getContent()) {
            sb.append("\n- ")
                    .append(course.title())
                    .append(" (")
                    .append(course.courseCode())
                    .append(", ")
                    .append(course.provider())
                    .append(')');
            c.add(new Citation("COURSE", course.courseCode(), course.title(), String.valueOf(course.provider())));
        }
        return new Draft(sb.toString(), c, false);
    }

    private UUID selfId(CurrentUser user, EmployeeScope scope) {
        return switch (scope) {
            case EmployeeScope.Self s -> s.employeeId();
            case EmployeeScope.Team t -> t.managerId();
            default -> {
                List<UUID> ids = jdbc.queryForList(
                        "select id from employees where lower(email_klx) = ? or lower(email) = ? or lower(client_email) = ?",
                        UUID.class,
                        user.email().toLowerCase(Locale.ROOT),
                        user.email().toLowerCase(Locale.ROOT),
                        user.email().toLowerCase(Locale.ROOT));
                yield ids.size() == 1 ? ids.getFirst() : null;
            }
        };
    }

    private static String help(AppRole role) {
        return switch (role) {
            case EMPLOYEE ->
                "You can ask: What is my compliance status? What mandatory training is pending? When is my next deadline? What do you recommend? How many requests are pending?";
            case MANAGER ->
                "You can ask: Which direct reports are at risk? Show my team's non-compliant obligations. What is my team's compliance? How many requests are pending approval?";
            case TRAINING ->
                "You can ask: Summarize org KPIs by BU. How many obligations are overdue? What changed in the last IFCAM sync? How many requests are pending approval?";
            case FINANCE ->
                "You can ask: How many requests are pending approval? Summarize org KPIs by BU. What is the company compliance rate?";
        };
    }

    private static Citation cite(ObligationDto o) {
        return new Citation(
                "OBLIGATION",
                o.id().toString(),
                title(o),
                o.complianceStatus() + (o.targetDate() == null ? "" : " due " + o.targetDate()));
    }

    private static String title(ObligationDto o) {
        if (o.course() != null) {
            return o.course().title() + " (" + o.course().courseCode() + ")";
        }
        return o.certification() == null ? o.kind() : o.certification().name();
    }

    private static String rate(RateDto r) {
        if (r == null || r.value() == null) {
            return "N/A";
        }
        return r.value().setScale(2, RoundingMode.HALF_UP) + "% (" + r.numerator() + "/" + r.denominator() + ")";
    }

    private static String counts(Map<String, Long> m) {
        List<String> parts = new ArrayList<>();
        m.forEach((k, v) -> {
            if (v != null && v > 0) {
                parts.add(label(k) + " " + v);
            }
        });
        return parts.isEmpty() ? "none" : String.join(", ", parts);
    }

    private static String label(String state) {
        return state == null ? "unknown" : state.toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private static String scopeLabel(EmployeeScope scope) {
        return switch (scope) {
            case EmployeeScope.All ignored -> "ORGANIZATION";
            case EmployeeScope.Self ignored -> "SELF";
            case EmployeeScope.Team ignored -> "TEAM";
            case EmployeeScope.Nobody ignored -> "NONE";
        };
    }

    private static String s(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static String cut(String v, int max) {
        return v == null || v.length() <= max ? v : v.substring(0, max);
    }

    @SuppressWarnings("unused")
    private static BigDecimal zero() {
        return BigDecimal.ZERO;
    }
}
