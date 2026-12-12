package com.talentflow_api.ai.service;

import com.talentflow_api.ai.service.AiAssistantService.Citation;
import com.talentflow_api.ai.service.SkillSignals.Course;
import com.talentflow_api.ai.service.SkillSignals.Learning;
import com.talentflow_api.ai.service.SkillSignals.Person;
import com.talentflow_api.ai.service.SkillTaxonomy.Role;
import com.talentflow_api.common.audit.AuditRecord;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.notifications.service.NotificationService;
import com.talentflow_api.notifications.service.NotificationService.NewNotification;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeScope;
import com.talentflow_api.requests.domain.NotificationType;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * AI-written career path: turns a goal in plain words ("I want to become a team lead") into a personal route through
 * the IFCAM, LinkedIn Learning and Pluralsight catalogue, with time estimates. Deterministic: the goal is matched to a
 * role blueprint, compared with the skills the person already trained, and the gaps are filled with catalogue courses
 * they have not finished yet.
 */
@Service
public class CareerPathService {

    static final int DEFAULT_HOURS_PER_WEEK = 2;
    static final int MAX_STEPS = 9;
    static final int MAX_PER_SKILL = 3;

    private static final Pattern FOUNDATION = Pattern.compile(
            "fundamental|essential|introduction|intro to|basics|getting started|learning |for beginners|101|foundations"
                    + "|what is|overview|primer|everyday");
    private static final Pattern PRACTICE = Pattern.compile(
            "role play|challenge|solution|practice|hands-on|hands on|build |building|writing |work with|apply|tips"
                    + "|how to|in action|workshop|developing |streamlining");
    private static final Pattern PROVE = Pattern.compile(
            "certificat|exam|deep dive|advanced|master|expert|strategy|architect|design patterns|from design to");

    public record CareerPathRequest(String goal, UUID employeeId, Integer hoursPerWeek) {}

    public record SkillGapDto(String skill, String label, int hue, int weight, int current, int after) {}

    public record StepDto(
            int order,
            String phase,
            UUID courseId,
            String title,
            String provider,
            String skill,
            String skillLabel,
            double hours,
            boolean hoursEstimated,
            int startWeek,
            int endWeek,
            String why,
            String url) {}

    public record PhaseDto(String id, String name, String description, int fromWeek, int toWeek, double hours) {}

    public record PeersDto(
            String jobTitle, long people, double averageCourses, String topSkillLabel, String sentence) {}

    public record CareerPathDto(
            UUID employeeId,
            String employeeName,
            String currentRole,
            boolean self,
            String goal,
            String targetRoleId,
            String targetRole,
            String headline,
            List<String> story,
            int readinessNow,
            int readinessAfter,
            List<SkillGapDto> skills,
            List<PhaseDto> phases,
            List<StepDto> steps,
            double totalHours,
            int weeks,
            int hoursPerWeek,
            LocalDate finishDate,
            PeersDto peers,
            boolean canSend,
            List<String> assumptions,
            String method,
            /** Who mapped the goal to a role: CLAUDE, KEYWORDS, or NONE (skills named in the goal). */
            String goalMatchedBy,
            /** How the story was written, for the "How I know" panel. */
            GroundedAnswerer.Grounding storyGrounding,
            Instant calculatedAt) {}

    public record StartDto(
            UUID employeeId,
            String employeeName,
            String jobTitle,
            String family,
            boolean self,
            List<String> suggestions) {}

    public record SendResultDto(boolean sent, String message) {}

    private final SkillSignals signals;
    private final CareerGoalReader goals;
    private final EmployeeAccessPolicy accessPolicy;
    private final BusinessParameterService parameters;
    private final NotificationService notifications;
    private final AuditTrail auditTrail;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public CareerPathService(
            SkillSignals signals,
            CareerGoalReader goals,
            EmployeeAccessPolicy accessPolicy,
            BusinessParameterService parameters,
            NotificationService notifications,
            AuditTrail auditTrail,
            JdbcTemplate jdbc,
            ObjectMapper mapper) {
        this.signals = signals;
        this.goals = goals;
        this.accessPolicy = accessPolicy;
        this.parameters = parameters;
        this.notifications = notifications;
        this.auditTrail = auditTrail;
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    /** Who the path is for, and goals that fit their current job. */
    @Transactional(readOnly = true)
    public StartDto start(CurrentUser user, UUID employeeId) {
        EmployeeScope scope = accessPolicy.scopeFor(user);
        Person p = target(scope, employeeId);
        return new StartDto(p.id(), p.fullName(), p.jobTitle(), p.family(), isSelf(scope, p), suggestions(p));
    }

    @Transactional
    public CareerPathDto plan(CurrentUser user, CareerPathRequest request) {
        CareerPathDto dto = build(user, request);
        remember(user, dto);
        return dto;
    }

    /** Sends the path to the person's in-app inbox (once per person, role and reference date). */
    @Transactional
    public SendResultDto send(CurrentUser user, CareerPathRequest request) {
        CareerPathDto dto = build(user, request);
        LocalDate ref = parameters.referenceDate();
        StringBuilder body = new StringBuilder();
        body.append(dto.self() ? "Your" : "A")
                .append(" route to ")
                .append(dto.targetRole())
                .append(": ")
                .append(dto.steps().size())
                .append(" steps, about ")
                .append(hoursText(dto.totalHours()))
                .append(" at ")
                .append(dto.hoursPerWeek())
                .append(" hours a week. Start with ");
        List<StepDto> courses =
                dto.steps().stream().filter(s -> s.courseId() != null).limit(3).toList();
        for (int i = 0; i < courses.size(); i++) {
            body.append(i == 0 ? "" : i == courses.size() - 1 ? " and " : ", ")
                    .append('"')
                    .append(courses.get(i).title())
                    .append('"')
                    .append(" (")
                    .append(providerLabel(courses.get(i).provider()))
                    .append(')');
        }
        body.append('.');
        boolean inserted = notifications.notify(new NewNotification(
                dto.employeeId(),
                null,
                NotificationType.RECOMMENDATION,
                cut("Your route to " + dto.targetRole(), 250),
                cut(body.toString(), 3900),
                "CAREER_PATH",
                dto.employeeId().toString(),
                "career-path:" + dto.employeeId() + ":"
                        + (dto.targetRoleId() == null ? dto.targetRole() : dto.targetRoleId()) + ":" + ref));
        auditTrail.record(new AuditRecord(
                "CAREER_PATH_SENT",
                "EMPLOYEE",
                dto.employeeId().toString(),
                user.role().name(),
                null,
                Map.of("targetRole", dto.targetRole(), "steps", dto.steps().size(), "sent", inserted),
                null,
                null,
                "Career path sent from future mode"));
        String who = dto.self() ? "your" : firstName(dto.employeeName()) + "'s";
        return new SendResultDto(
                inserted, inserted ? "Sent to " + who + " inbox." : "This route is already in " + who + " inbox.");
    }

    // ------------------------------------------------------------------ build

    CareerPathDto build(CurrentUser user, CareerPathRequest request) {
        String goal = request.goal() == null ? "" : request.goal().trim();
        if (goal.length() < 3) {
            throw new DomainException(
                    "CAREER_PATH_GOAL_REQUIRED", HttpStatus.BAD_REQUEST, "Tell me where you want to go.");
        }
        if (goal.length() > 300) {
            goal = goal.substring(0, 300);
        }
        int hpw = request.hoursPerWeek() == null
                ? DEFAULT_HOURS_PER_WEEK
                : Math.max(1, Math.min(10, request.hoursPerWeek()));
        LocalDate ref = parameters.referenceDate();
        EmployeeScope scope = accessPolicy.scopeFor(user);
        Person person = target(scope, request.employeeId());
        boolean self = isSelf(scope, person);

        CareerGoalReader.Match match = goals.match(goal, ref);
        Role role = match.role();
        Map<String, Double> blueprint = new LinkedHashMap<>();
        String targetLabel;
        if (role != null) {
            role.blueprint().entrySet().stream()
                    .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                    .forEach(e -> blueprint.put(e.getKey(), e.getValue()));
            targetLabel = role.label();
        } else {
            Set<String> named = SkillTaxonomy.skillsIn(goal);
            if (named.isEmpty()) {
                throw new DomainException(
                        "CAREER_PATH_GOAL_UNCLEAR",
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "I could not tell which role or skill you mean. Try \"I want to become a team lead\", \"tech lead\","
                                + " \"data analyst\" or a skill such as \"Docker\" or \"Power BI\".");
            }
            named.forEach(s -> blueprint.put(s, 1.0));
            targetLabel = "stronger "
                    + String.join(
                            " and ",
                            named.stream().map(s -> SkillTaxonomy.phrase(s)).toList());
        }

        Map<UUID, Course> courses = signals.courses();
        Learning learning = signals.learning(courses, person.id(), ref).getOrDefault(person.id(), new Learning());

        // gaps, biggest first
        List<String> gapOrder = blueprint.keySet().stream()
                .filter(s -> blueprint.get(s) - learning.level(s) > 0.05)
                .sorted(Comparator.comparingDouble(
                        (String s) -> -(blueprint.get(s) - learning.level(s)) * (0.5 + blueprint.get(s))))
                .toList();

        // pick courses per gap
        Set<String> usedTitles = new HashSet<>();
        Map<String, Double> plannedPoints = new HashMap<>();
        record Pick(Course course, String skill, String stage, int skillRank, int indexInSkill) {}
        List<Pick> picks = new ArrayList<>();
        int rank = 0;
        for (String skill : gapOrder) {
            if (picks.size() >= MAX_STEPS - 1) {
                break;
            }
            double neededHours = (blueprint.get(skill) - learning.level(skill)) * SkillSignals.SOLID_HOURS;
            List<Course> candidates = courses.values().stream()
                    .filter(Course::active)
                    .filter(c -> c.skills().contains(skill))
                    .filter(c -> !learning.completedCourses.contains(c.id()))
                    .sorted(Comparator.comparingDouble((Course c) -> -relevance(c, skill, role))
                            .thenComparing(Course::title))
                    .toList();
            double got = 0;
            int n = 0;
            for (Course c : candidates) {
                String key = titleKey(c.title());
                if (usedTitles.contains(key)) {
                    continue;
                }
                usedTitles.add(key);
                picks.add(new Pick(c, skill, stage(c.title()), rank, n));
                for (String s : c.skills()) {
                    plannedPoints.merge(s, c.hours(), Double::sum);
                }
                got += c.hours();
                n++;
                if (got >= neededHours || n >= MAX_PER_SKILL || picks.size() >= MAX_STEPS - 1) {
                    break;
                }
            }
            rank++;
        }

        // foundations first, then practice, then prove it; inside a phase, biggest gap first
        List<String> phaseOrder = List.of("foundation", "practice", "prove");
        picks.sort(Comparator.comparingInt((Pick p) -> phaseOrder.indexOf(p.stage()))
                .thenComparingInt(Pick::skillRank)
                .thenComparingInt(Pick::indexInSkill));

        String you = self ? "you" : firstName(person.fullName());
        String your = self ? "your" : firstName(person.fullName()) + "'s";
        List<StepDto> steps = new ArrayList<>();
        double cum = 0;
        Set<String> introduced = new HashSet<>();
        for (Pick p : picks) {
            Course c = p.course();
            int start = (int) Math.floor(cum / hpw) + 1;
            cum += c.hours();
            int end = Math.max(start, (int) Math.ceil(cum / hpw));
            String why;
            double w = blueprint.get(p.skill());
            int cur = (int) Math.round(learning.level(p.skill()) * 100);
            if (introduced.add(p.skill())) {
                why = (p.skillRank() == 0 ? "Biggest gap. " : "")
                        + (role != null ? targetLabel + "s lean on " : "Your goal needs ")
                        + SkillTaxonomy.phrase(p.skill())
                        + (cur == 0
                                ? " and " + you + (self ? " have" : " has") + " no training in it yet."
                                : " (" + Math.round(w * 100) + "% needed, " + you + (self ? " are" : " is") + " at "
                                        + cur + "%).");
            } else {
                why = switch (p.stage()) {
                    case "practice" -> "Puts " + SkillTaxonomy.phrase(p.skill()) + " into practice.";
                    case "prove" -> "Takes " + SkillTaxonomy.phrase(p.skill()) + " to the next level.";
                    default -> "Rounds out the basics of " + SkillTaxonomy.phrase(p.skill()) + ".";
                };
            }
            if (c.hoursEstimated()) {
                why += " Duration estimated.";
            }
            steps.add(new StepDto(
                    steps.size() + 1,
                    p.stage(),
                    c.id(),
                    c.title(),
                    c.provider(),
                    p.skill(),
                    SkillTaxonomy.label(p.skill()),
                    round1(c.hours()),
                    c.hoursEstimated(),
                    start,
                    end,
                    why,
                    url(c.id())));
        }
        int weeks = Math.max(1, (int) Math.ceil(cum / hpw));
        String lead = gapOrder.isEmpty() ? "core skills" : SkillTaxonomy.phrase(gapOrder.getFirst());
        steps.add(new StepDto(
                steps.size() + 1,
                "prove",
                null,
                role != null
                        ? "Ask for a stretch task as " + article(targetLabel) + " " + targetLabel
                        : "Use it on a real piece of work",
                null,
                gapOrder.isEmpty() ? null : gapOrder.getFirst(),
                gapOrder.isEmpty() ? null : SkillTaxonomy.label(gapOrder.getFirst()),
                0,
                false,
                weeks,
                weeks,
                "Proof beats certificates: one real task in " + lead + ", agreed with " + (self ? "your" : "their")
                        + " manager.",
                null));

        // readiness before and after
        double wSum =
                blueprint.values().stream().mapToDouble(Double::doubleValue).sum();
        double now = 0;
        double after = 0;
        List<SkillGapDto> skillDtos = new ArrayList<>();
        for (Map.Entry<String, Double> e : blueprint.entrySet()) {
            double cur = learning.level(e.getKey());
            double aft = Math.min(
                    1.0,
                    (learning.points.getOrDefault(e.getKey(), 0.0) + plannedPoints.getOrDefault(e.getKey(), 0.0))
                            / SkillSignals.SOLID_HOURS);
            now += Math.min(cur, e.getValue());
            after += Math.min(aft, e.getValue());
            skillDtos.add(new SkillGapDto(
                    e.getKey(),
                    SkillTaxonomy.label(e.getKey()),
                    SkillTaxonomy.skill(e.getKey())
                            .map(SkillTaxonomy.Skill::hue)
                            .orElse(200),
                    (int) Math.round(e.getValue() * 100),
                    (int) Math.round(cur * 100),
                    (int) Math.round(aft * 100)));
        }
        int readinessNow = (int) Math.round(now / wSum * 100);
        int readinessAfter = (int) Math.round(after / wSum * 100);

        List<PhaseDto> phases = new ArrayList<>();
        for (String ph : phaseOrder) {
            List<StepDto> in = steps.stream().filter(s -> s.phase().equals(ph)).toList();
            if (in.isEmpty()) {
                continue;
            }
            phases.add(new PhaseDto(
                    ph,
                    switch (ph) {
                        case "foundation" -> "Foundations";
                        case "practice" -> "Practice";
                        default -> "Prove it";
                    },
                    switch (ph) {
                        case "foundation" -> "Learn the language of the role.";
                        case "practice" -> "Try it in short, hands-on sessions.";
                        default -> "Go deeper and show it on real work.";
                    },
                    in.stream().mapToInt(StepDto::startWeek).min().orElse(1),
                    in.stream().mapToInt(StepDto::endWeek).max().orElse(1),
                    round1(in.stream().mapToDouble(StepDto::hours).sum())));
        }

        LocalDate finish = ref.plusWeeks(weeks);
        int courseCount = (int) steps.stream().filter(s -> s.courseId() != null).count();
        String headline = (self ? firstName(person.fullName()) + ", here is your route to " : your + " route to ")
                + targetLabel + ": " + courseCount + " course" + (courseCount == 1 ? "" : "s") + ", about "
                + hoursText(cum) + ", done by " + finish.format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH))
                + " at " + hpw + " hours a week.";
        PeersDto peers = role == null ? null : peers(role);

        List<String> story = new ArrayList<>();
        if (role != null && person.jobTitle() != null && person.jobTitle().equalsIgnoreCase(role.jobTitle())) {
            story.add((self ? "You are" : firstName(person.fullName()) + " is") + " already " + article(targetLabel)
                    + " " + targetLabel + ", so this route sharpens the role instead of reaching it.");
        } else if (person.jobTitle() != null) {
            story.add("From " + person.jobTitle() + " to " + targetLabel + ". "
                    + (self ? "You are" : firstName(person.fullName()) + " is") + " " + readinessNow
                    + "% ready today and about " + readinessAfter + "% after this route.");
        } else {
            story.add((self ? "You are " : firstName(person.fullName()) + " is ") + readinessNow
                    + "% ready today and about " + readinessAfter + "% after this route.");
        }
        if (!gapOrder.isEmpty()) {
            story.add("The route focuses on "
                    + joinLabels(gapOrder.stream().limit(3).toList()) + ", the skills "
                    + (role != null ? targetLabel + "s need" : "this goal needs") + " most that " + you
                    + " trained least.");
        } else {
            story.add((self ? "You already cover" : firstName(person.fullName()) + " already covers")
                    + " every skill this role needs. The route keeps them fresh.");
        }
        Map<String, Long> byProvider = new LinkedHashMap<>();
        steps.stream().filter(s -> s.provider() != null).forEach(s -> byProvider.merge(s.provider(), 1L, Long::sum));
        if (!byProvider.isEmpty()) {
            List<String> parts = byProvider.entrySet().stream()
                    .map(e -> e.getValue() + " " + providerLabel(e.getKey()))
                    .toList();
            String mix = parts.size() == 1
                    ? parts.getFirst()
                    : String.join(", ", parts.subList(0, parts.size() - 1)) + " and " + parts.getLast();
            story.add("It mixes " + mix + " courses, none of which " + you + (self ? " have" : " has")
                    + " finished yet.");
        }
        if (peers != null) {
            story.add(peers.sentence());
        }

        CareerGoalReader.Story told = goals.story(
                story,
                storyFacts(
                        person,
                        self,
                        targetLabel,
                        readinessNow,
                        readinessAfter,
                        gapOrder,
                        steps,
                        cum,
                        weeks,
                        hpw,
                        finish),
                self,
                ref);

        return new CareerPathDto(
                person.id(),
                person.fullName(),
                person.jobTitle(),
                self,
                goal,
                role == null ? null : role.id(),
                targetLabel,
                headline,
                told.sentences(),
                readinessNow,
                readinessAfter,
                skillDtos,
                phases,
                steps,
                round1(cum),
                weeks,
                hpw,
                finish,
                peers,
                true,
                List.of(
                        "LinkedIn Learning has no durations in the catalogue: short items count 15 minutes, courses 1 h 15,"
                                + " professional certificates and deep dives 3 h.",
                        "Readiness compares trained hours per skill with the role blueprint (3 hours make a skill solid).",
                        "Weeks assume " + hpw + " learning hours a week from " + ref + "."),
                ("CLAUDE".equals(match.by())
                                ? "Claude read the goal and picked the closest role blueprint from TalentFlow's list (the"
                                        + " skills the role needs and how much)."
                                : "The goal is matched to a role blueprint by keywords (the skills the role needs and how"
                                        + " much).")
                        + " Skills already trained are read from finished courses. Each gap is filled with catalogue"
                        + " courses not finished yet, foundations first. Courses, hours and readiness are computed by"
                        + " code; Claude only words the story.",
                match.by(),
                told.grounding(),
                Instant.now());
    }

    // ---------------------------------------------------------------- helpers

    /** The computed figures of the route, as facts for the story. */
    static List<Citation> storyFacts(
            Person person,
            boolean self,
            String targetLabel,
            int readinessNow,
            int readinessAfter,
            List<String> gapOrder,
            List<StepDto> steps,
            double hours,
            int weeks,
            int hoursPerWeek,
            LocalDate finish) {
        List<Citation> c = new ArrayList<>();
        c.add(new Citation(
                "PERSON", null, "Who", self ? "the user themself" : "first name " + firstName(person.fullName())));
        if (person.jobTitle() != null) {
            c.add(new Citation("PERSON", null, "Current job", person.jobTitle()));
        }
        c.add(new Citation("ROUTE", null, "Target", targetLabel));
        c.add(new Citation("ROUTE", null, "Readiness today", readinessNow + " percent"));
        c.add(new Citation("ROUTE", null, "Readiness after the route", readinessAfter + " percent"));
        if (!gapOrder.isEmpty()) {
            c.add(new Citation(
                    "ROUTE",
                    null,
                    "Biggest skill gaps, largest first",
                    String.join(
                            ", ",
                            gapOrder.stream().limit(3).map(SkillTaxonomy::label).toList())));
        }
        List<StepDto> courses = steps.stream().filter(s -> s.courseId() != null).toList();
        c.add(new Citation("ROUTE", null, "Courses in the route", Integer.toString(courses.size())));
        c.add(new Citation("ROUTE", null, "Total learning time", hoursText(hours)));
        c.add(new Citation("ROUTE", null, "Pace", hoursPerWeek + " hours a week"));
        c.add(new Citation("ROUTE", null, "Duration", weeks + " week" + (weeks == 1 ? "" : "s")));
        c.add(new Citation(
                "ROUTE", null, "Done by", finish.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH))));
        for (StepDto s : courses.stream().limit(3).toList()) {
            c.add(new Citation(
                    "COURSE",
                    s.courseId() == null ? null : s.courseId().toString(),
                    "Step " + s.order() + " (" + s.phase() + ")",
                    s.title() + ", " + providerLabel(s.provider()) + ", " + hoursText(s.hours())));
        }
        return c;
    }

    private Person target(EmployeeScope scope, UUID employeeId) {
        UUID id = employeeId;
        if (id == null) {
            id = switch (scope) {
                case EmployeeScope.Self self -> self.employeeId();
                case EmployeeScope.Team team -> team.managerId();
                default -> null;
            };
        }
        if (id == null) {
            throw new DomainException(
                    "CAREER_PATH_EMPLOYEE_REQUIRED", HttpStatus.BAD_REQUEST, "Pick a person to chart a path for.");
        }
        List<Person> found = signals.people(id);
        if (found.isEmpty()) {
            throw new DomainException("EMPLOYEE_NOT_FOUND", HttpStatus.NOT_FOUND, "That person was not found.");
        }
        Person p = found.getFirst();
        boolean allowed = switch (scope) {
            case EmployeeScope.All ignored -> true;
            case EmployeeScope.Self self -> self.employeeId().equals(p.id());
            case EmployeeScope.Team team ->
                team.managerId().equals(p.id()) || team.managerId().equals(p.managerId());
            case EmployeeScope.Nobody ignored -> false;
        };
        if (!allowed) {
            throw new DomainException(
                    "CAREER_PATH_FORBIDDEN",
                    HttpStatus.FORBIDDEN,
                    "You can only chart a path for people you look after.");
        }
        return p;
    }

    private static boolean isSelf(EmployeeScope scope, Person p) {
        return switch (scope) {
            case EmployeeScope.Self self -> self.employeeId().equals(p.id());
            case EmployeeScope.Team team -> team.managerId().equals(p.id());
            default -> false;
        };
    }

    static List<String> suggestions(Person p) {
        return switch (p.family()) {
            case "engineering" ->
                List.of(
                        "I want to become a tech lead",
                        "I want to grow into a solution architect",
                        "I want to work with AI every day");
            case "data" ->
                List.of(
                        "I want to become a data engineer",
                        "I want to become an AI specialist",
                        "I want to become a tech lead");
            case "quality" ->
                List.of(
                        "I want to become a QA automation engineer",
                        "I want to move into DevOps",
                        "I want to become a team lead");
            case "operations" ->
                List.of(
                        "I want to become a DevOps engineer",
                        "I want to become a security specialist",
                        "I want to become a team lead");
            case "leadership" ->
                List.of(
                        "I want to lead a bigger team",
                        "I want to become a scrum master",
                        "I want to use AI to run my projects");
            case "business" ->
                List.of(
                        "I want to become a product owner",
                        "I want to become a project manager",
                        "I want to become a data analyst");
            case "support" ->
                List.of(
                        "I want to become a data analyst",
                        "I want to become a team lead",
                        "I want to get better at AI");
            default ->
                List.of(
                        "I want to become a team lead",
                        "I want to become a fullstack developer",
                        "I want to become an AI specialist");
        };
    }

    private static double relevance(Course c, String skill, Role role) {
        double r = 0;
        String t = SkillTaxonomy.norm(c.title());
        if (!c.skills().isEmpty() && c.skills().getFirst().equals(skill)) {
            r += 2;
        }
        if (SkillTaxonomy.looksEnglish(c.title())) {
            r += 3;
        }
        if (role != null) {
            for (String s : role.synonyms()) {
                if (s.trim().length() > 3 && t.contains(s)) {
                    r += 2;
                    break;
                }
            }
        }
        if ("PLURALSIGHT".equals(c.provider())) {
            r += 0.8;
        }
        if ("IFCAM".equals(c.provider())) {
            r += 0.6;
        }
        if (t.contains("interview") || t.contains("job ")) {
            r -= 2;
        }
        if (t.contains("offre suspendue") || t.contains("(20") || t.contains(" 20")) {
            r -= 2;
        }
        if (FOUNDATION.matcher(t).find()) {
            r += 0.5;
        }
        // short role plays and challenges are good, but not as the whole route
        if (c.hours() < 0.3) {
            r -= 0.7;
        }
        // stable order without always picking the same alphabetical course
        r += (Math.abs(c.id().hashCode()) % 100) / 1000.0;
        return r;
    }

    static String stage(String title) {
        String t = SkillTaxonomy.norm(title);
        if (PROVE.matcher(t).find()) {
            return "prove";
        }
        if (PRACTICE.matcher(t).find()) {
            return "practice";
        }
        return "foundation";
    }

    private static String titleKey(String title) {
        return SkillTaxonomy.norm(title)
                .replaceAll("\\(?\\b(19|20)\\d\\d\\b\\)?", "")
                .replaceAll("[^a-z0-9]", "");
    }

    private String url(UUID courseId) {
        List<String> u = jdbc.queryForList("select external_url from courses where id = ?", String.class, courseId);
        return u.isEmpty() || u.getFirst() == null || !u.getFirst().startsWith("http") ? null : u.getFirst();
    }

    private PeersDto peers(Role role) {
        List<Person> all = signals.people(null).stream()
                .filter(p -> p.jobTitle() != null && p.jobTitle().equalsIgnoreCase(role.jobTitle()))
                .toList();
        if (all.isEmpty()) {
            return new PeersDto(
                    role.jobTitle(), 0, 0, null, "Nobody holds this title here yet, so you would be among the first.");
        }
        Map<UUID, Course> courses = signals.courses();
        Map<UUID, Learning> learning = signals.learning(courses, null, parameters.referenceDate());
        double completed = 0;
        Map<String, Double> skillHours = new HashMap<>();
        for (Person p : all) {
            Learning l = learning.get(p.id());
            if (l != null) {
                completed += l.completed;
                l.points.forEach((k, v) -> skillHours.merge(k, v, Double::sum));
            }
        }
        String top = skillHours.entrySet().stream()
                .filter(e -> !e.getKey().equals("ethics") && !e.getKey().equals("security"))
                .max(Map.Entry.comparingByValue())
                .map(e -> SkillTaxonomy.phrase(e.getKey()))
                .orElse(null);
        double avg = Math.round(completed / all.size() * 10) / 10.0;
        String sentence = all.size() + " "
                + (all.size() == 1
                        ? "person is " + article(role.label()) + " " + role.label()
                        : "people are " + role.label() + "s")
                + " here today"
                + (top == null ? "." : ". Beyond mandatory training, they learned most in " + top + ".");
        return new PeersDto(role.jobTitle(), all.size(), avg, top, sentence);
    }

    private void remember(CurrentUser user, CareerPathDto dto) {
        String text = cut(dto.headline(), 4000);
        List<String> last = jdbc.queryForList(
                "select recommendation_text from ai_recommendations where audience_role = ? and scope_type = 'EMPLOYEE'"
                        + " and scope_key = ? order by created_at desc limit 1",
                String.class,
                user.role().name(),
                dto.employeeId().toString());
        if (!last.isEmpty() && last.getFirst().equals(text)) {
            return;
        }
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("source", "CAREER_PATH");
        evidence.put("goal", dto.goal());
        evidence.put("targetRole", dto.targetRole());
        evidence.put(
                "courseIds",
                dto.steps().stream()
                        .filter(s -> s.courseId() != null)
                        .map(s -> s.courseId().toString())
                        .toList());
        evidence.put("referenceDate", parameters.referenceDate().toString());
        jdbc.update(
                """
                insert into ai_recommendations (id, interaction_id, audience_role, scope_type, scope_key, recommendation_text,
                    evidence_refs, created_at, updated_at, created_by, updated_by)
                values (gen_random_uuid(), null, ?, 'EMPLOYEE', ?, ?, cast(? as jsonb), now(), now(), ?, ?)
                """,
                user.role().name(),
                dto.employeeId().toString(),
                text,
                mapper.writeValueAsString(evidence),
                user.email(),
                user.email());
    }

    private static String joinLabels(List<String> skills) {
        List<String> l = skills.stream().map(s -> SkillTaxonomy.phrase(s)).toList();
        if (l.size() == 1) {
            return l.getFirst();
        }
        return String.join(", ", l.subList(0, l.size() - 1)) + " and " + l.getLast();
    }

    static String providerLabel(String code) {
        return switch (code == null ? "" : code) {
            case "LINKEDIN" -> "LinkedIn Learning";
            case "PLURALSIGHT" -> "Pluralsight";
            case "IFCAM" -> "IFCAM";
            default -> code;
        };
    }

    static String hoursText(double h) {
        if (h < 1) {
            return Math.max(15, Math.round(h * 60 / 15) * 15) + " minutes";
        }
        long whole = Math.round(h);
        return whole + " hour" + (whole == 1 ? "" : "s");
    }

    private static String article(String word) {
        return word != null && !word.isEmpty() && "AEIOUaeiou".indexOf(word.charAt(0)) >= 0 ? "an" : "a";
    }

    static String firstName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "They";
        }
        return fullName.trim().split("\\s+")[0];
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
