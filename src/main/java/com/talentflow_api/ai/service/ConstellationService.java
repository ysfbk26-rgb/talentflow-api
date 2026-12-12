package com.talentflow_api.ai.service;

import com.talentflow_api.ai.service.SkillSignals.Course;
import com.talentflow_api.ai.service.SkillSignals.Learning;
import com.talentflow_api.ai.service.SkillSignals.Person;
import com.talentflow_api.ai.service.SkillTaxonomy.Family;
import com.talentflow_api.ai.service.SkillTaxonomy.Skill;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeScope;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Skill constellation: every active employee is a star whose brightness grows with what they learned and the
 * certifications they hold; skills a job family needs but hardly anyone in it has trained show as dark gaps.
 * People outside the caller's scope stay anonymous (no id, name or job title).
 */
@Service
public class ConstellationService {

    /** A person "has" a skill from this level on (one hour of learning in it). */
    static final double HAS_SKILL = 1.0 / SkillSignals.SOLID_HOURS;

    /** A required skill is a gap when fewer than this share of the family has it. */
    static final double GAP_COVERAGE = 0.25;

    public record SkillDto(String id, String label, int hue, long learners, double coverage, long catalogueCourses) {}

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record StarDto(
            UUID id,
            String name,
            String jobTitle,
            String family,
            double brightness,
            String topSkill,
            Map<String, Integer> levels,
            Integer completedCourses,
            Integer certifications,
            Double hours,
            LocalDate lastActivity,
            boolean self,
            boolean named) {}

    public record GapDto(
            String family,
            String familyLabel,
            String skill,
            String skillLabel,
            double coverage,
            long learners,
            long people,
            long catalogueCourses,
            String sentence) {}

    public record FamilyDto(
            String id, String label, long people, double brightness, List<String> required, List<GapDto> gaps) {}

    public record ConstellationDto(
            String scope,
            LocalDate referenceDate,
            List<SkillDto> skills,
            List<FamilyDto> families,
            List<StarDto> stars,
            List<GapDto> gaps,
            List<String> insights,
            String method,
            Instant calculatedAt) {}

    private final SkillSignals signals;
    private final EmployeeAccessPolicy accessPolicy;
    private final BusinessParameterService parameters;

    public ConstellationService(
            SkillSignals signals, EmployeeAccessPolicy accessPolicy, BusinessParameterService parameters) {
        this.signals = signals;
        this.accessPolicy = accessPolicy;
        this.parameters = parameters;
    }

    @Transactional(readOnly = true)
    public ConstellationDto constellation(CurrentUser user) {
        LocalDate ref = parameters.referenceDate();
        EmployeeScope scope = accessPolicy.scopeFor(user);
        Map<UUID, Course> courses = signals.courses();
        List<Person> people = signals.people(null);
        Map<UUID, Learning> learning = signals.learning(courses, null, ref);
        Learning none = new Learning();

        Map<String, Long> catalogue = new HashMap<>();
        for (Course c : courses.values()) {
            if (c.active()) {
                c.skills().forEach(s -> catalogue.merge(s, 1L, Long::sum));
            }
        }

        UUID selfId = switch (scope) {
            case EmployeeScope.Self self -> self.employeeId();
            case EmployeeScope.Team team -> team.managerId();
            default -> null;
        };

        List<StarDto> stars = new ArrayList<>(people.size());
        Map<String, long[]> familyCount = new LinkedHashMap<>();
        Map<String, double[]> familyBright = new HashMap<>();
        Map<String, Map<String, Long>> familySkill = new HashMap<>();
        Map<String, Long> skillLearners = new HashMap<>();
        long learners = 0;
        for (Person p : people) {
            Learning l = learning.getOrDefault(p.id(), none);
            double bright = brightness(l);
            String top = topSkill(l);
            boolean named = inScope(scope, p);
            boolean self = p.id().equals(selfId);
            familyCount.computeIfAbsent(p.family(), k -> new long[1])[0]++;
            familyBright.computeIfAbsent(p.family(), k -> new double[1])[0] += bright;
            if (l.completed > 0) {
                learners++;
            }
            for (Skill s : SkillTaxonomy.SKILLS) {
                if (l.level(s.id()) >= HAS_SKILL) {
                    familySkill
                            .computeIfAbsent(p.family(), k -> new HashMap<>())
                            .merge(s.id(), 1L, Long::sum);
                    skillLearners.merge(s.id(), 1L, Long::sum);
                }
            }
            stars.add(
                    named
                            ? new StarDto(
                                    p.id(),
                                    p.fullName(),
                                    p.jobTitle(),
                                    p.family(),
                                    round(bright),
                                    top,
                                    levels(l),
                                    l.completed,
                                    l.certifications,
                                    Math.round(l.hours * 10) / 10.0,
                                    l.lastActivity,
                                    self,
                                    true)
                            : new StarDto(
                                    null,
                                    null,
                                    null,
                                    p.family(),
                                    round(bright),
                                    top,
                                    null,
                                    null,
                                    null,
                                    null,
                                    null,
                                    false,
                                    false));
        }

        long total = people.size();
        List<SkillDto> skills = SkillTaxonomy.SKILLS.stream()
                .map(s -> new SkillDto(
                        s.id(),
                        s.label(),
                        s.hue(),
                        skillLearners.getOrDefault(s.id(), 0L),
                        total == 0 ? 0 : round(skillLearners.getOrDefault(s.id(), 0L) / (double) total),
                        catalogue.getOrDefault(s.id(), 0L)))
                .toList();

        List<FamilyDto> families = new ArrayList<>();
        List<GapDto> gaps = new ArrayList<>();
        for (Family f : SkillTaxonomy.FAMILIES) {
            long n = familyCount.getOrDefault(f.id(), new long[1])[0];
            if (n == 0) {
                continue;
            }
            List<GapDto> fGaps = new ArrayList<>();
            for (String s : f.required()) {
                long has = familySkill.getOrDefault(f.id(), Map.of()).getOrDefault(s, 0L);
                double cov = has / (double) n;
                if (cov < GAP_COVERAGE && n >= 5) {
                    long cat = catalogue.getOrDefault(s, 0L);
                    fGaps.add(new GapDto(
                            f.id(),
                            f.label(),
                            s,
                            SkillTaxonomy.label(s),
                            round(cov),
                            has,
                            n,
                            cat,
                            gapSentence(f, s, has, n, cat)));
                }
            }
            gaps.addAll(fGaps);
            families.add(
                    new FamilyDto(f.id(), f.label(), n, round(familyBright.get(f.id())[0] / n), f.required(), fGaps));
        }
        gaps.sort(Comparator.comparingDouble((GapDto g) -> -(g.people() * (1 - g.coverage()))));

        return new ConstellationDto(
                label(scope),
                ref,
                skills,
                families,
                stars,
                gaps.stream().limit(8).toList(),
                insights(stars, families, gaps, learners, total),
                "Skills are read from finished courses: each catalogue course is tagged with the skills its title"
                        + " names. One hour of learning in a skill lights it up, three hours make it solid. Brightness"
                        + " adds up skill levels and valid certifications. A gap is a skill a job family needs that"
                        + " fewer than 25% of its people have trained.",
                Instant.now());
    }

    static double brightness(Learning l) {
        double b = 0.08 + 0.22 * l.breadth() + 0.15 * l.certifications + (l.completed > 0 ? 0.05 : 0);
        return Math.min(1.0, b);
    }

    static String topSkill(Learning l) {
        String best = null;
        double max = 0;
        for (Map.Entry<String, Double> e : l.points.entrySet()) {
            if (e.getValue() > max) {
                max = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }

    static Map<String, Integer> levels(Learning l) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Skill s : SkillTaxonomy.SKILLS) {
            int v = (int) Math.round(l.level(s.id()) * 100);
            if (v > 0) {
                out.put(s.id(), v);
            }
        }
        return out;
    }

    private static boolean inScope(EmployeeScope scope, Person p) {
        return switch (scope) {
            case EmployeeScope.All ignored -> true;
            case EmployeeScope.Self self -> self.employeeId().equals(p.id());
            case EmployeeScope.Team team ->
                team.managerId().equals(p.id()) || team.managerId().equals(p.managerId());
            case EmployeeScope.Nobody ignored -> false;
        };
    }

    private static String gapSentence(Family f, String skill, long has, long n, long catalogue) {
        String share = has == 0
                ? "Nobody"
                : Math.round(has * 100.0 / n) == 0 ? "Under 1% of" : "Only " + pct(has / (double) n) + " of";
        String in = has == 0 ? " in " + f.label() : " " + f.label();
        return share + in + " has trained in " + SkillTaxonomy.phrase(skill)
                + (catalogue > 0 ? ", while the catalogue already offers " + catalogue + " courses for it." : ".");
    }

    private static List<String> insights(
            List<StarDto> stars, List<FamilyDto> families, List<GapDto> gaps, long learners, long total) {
        List<String> out = new ArrayList<>();
        out.add(String.format(
                java.util.Locale.ROOT, "%,d stars. %,d of them have finished at least one course.", total, learners));
        families.stream()
                .filter(f -> f.people() >= 5)
                .max(Comparator.comparingDouble(FamilyDto::brightness))
                .ifPresent(f -> out.add(f.label() + " shines brightest right now."));
        if (!gaps.isEmpty()) {
            out.add("Darkest gap: "
                    + Character.toLowerCase(gaps.getFirst().sentence().charAt(0))
                    + gaps.getFirst().sentence().substring(1));
        }
        stars.stream()
                .filter(StarDto::self)
                .findFirst()
                .ifPresent(me -> out.add(
                        me.topSkill() == null
                                ? "Your star is waiting for its first course. Chart a path to light it up."
                                : "Your star shines at " + pct(me.brightness()) + ", strongest in "
                                        + SkillTaxonomy.phrase(me.topSkill()) + "."));
        return out;
    }

    private static String pct(double v) {
        return Math.round(v * 100) + "%";
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    private static String label(EmployeeScope scope) {
        return switch (scope) {
            case EmployeeScope.All ignored -> "ORGANIZATION";
            case EmployeeScope.Self ignored -> "SELF";
            case EmployeeScope.Team ignored -> "TEAM";
            case EmployeeScope.Nobody ignored -> "NONE";
        };
    }
}
