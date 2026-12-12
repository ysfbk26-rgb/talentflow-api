package com.talentflow_api.ai.service;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Reads skill signals from the learning evidence: every completed (or partly done) course adds its hours to the skills
 * the course teaches. Three hours of learning in a skill counts as a solid level (1.0).
 */
@Component
class SkillSignals {

    /** Hours of learning in one skill that count as a solid level. */
    static final double SOLID_HOURS = 3.0;

    record Course(
            UUID id,
            String provider,
            String title,
            String category,
            boolean active,
            double hours,
            boolean hoursEstimated,
            List<String> skills) {}

    record Person(
            UUID id,
            String fullName,
            String jobTitle,
            String seniority,
            String businessUnit,
            UUID managerId,
            String family) {}

    /** Learning of one employee: points per skill, finished courses, valid certifications. */
    static final class Learning {
        final Map<String, Double> points = new LinkedHashMap<>();
        final java.util.Set<UUID> completedCourses = new java.util.HashSet<>();
        int completed;
        double hours;
        int certifications;
        LocalDate lastActivity;

        double level(String skill) {
            return Math.min(1.0, points.getOrDefault(skill, 0.0) / SOLID_HOURS);
        }

        double breadth() {
            double sum = 0;
            for (String s : points.keySet()) {
                sum += level(s);
            }
            return sum;
        }
    }

    private final JdbcTemplate jdbc;

    SkillSignals(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Map<UUID, Course> courses() {
        Map<UUID, Course> out = new LinkedHashMap<>();
        jdbc.query("""
                select c.id, p.code, c.title, c.category, c.active, c.duration_hours
                from courses c join learning_providers p on p.id = c.provider_id
                """, rs -> {
            String provider = rs.getString(2);
            String title = rs.getString(3);
            BigDecimal duration = rs.getBigDecimal(6);
            UUID id = rs.getObject(1, UUID.class);
            out.put(
                    id,
                    new Course(
                            id,
                            provider,
                            title,
                            rs.getString(4),
                            rs.getBoolean(5),
                            SkillTaxonomy.hours(provider, title, duration),
                            SkillTaxonomy.hoursEstimated(duration),
                            SkillTaxonomy.isNoise(title) ? List.of() : SkillTaxonomy.classify(title, provider)));
        });
        return out;
    }

    /** Active employees, optionally only one. */
    // S2077 reviewed: every user-supplied value is bound through a '?' JDBC parameter; only compile-time constant
    // SQL fragments (static column names, scope/filter clauses) are concatenated, never request input.
    @SuppressWarnings("java:S2077")
    List<Person> people(UUID onlyEmployee) {
        String where = onlyEmployee == null ? "e.active" : "e.id = ?";
        Object[] args = onlyEmployee == null ? new Object[0] : new Object[] {onlyEmployee};
        return jdbc.query(
                """
                select e.id, e.full_name, e.job_title, e.seniority, bu.canonical_name, e.manager_id
                from employees e left join business_units bu on bu.id = e.primary_business_unit_id
                where %s order by e.full_name
                """.formatted(where),
                (rs, i) -> new Person(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        blankToNull(rs.getString(3)),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getObject(6, UUID.class),
                        SkillTaxonomy.familyOf(rs.getString(3))),
                args);
    }

    /** Learning per employee (all employees when onlyEmployee is null). */
    // S2077 reviewed: every user-supplied value is bound through a '?' JDBC parameter; only compile-time constant
    // SQL fragments (static column names, scope/filter clauses) are concatenated, never request input.
    @SuppressWarnings("java:S2077")
    Map<UUID, Learning> learning(Map<UUID, Course> courses, UUID onlyEmployee, LocalDate ref) {
        Map<UUID, Learning> out = new HashMap<>();
        String filter = onlyEmployee == null ? "" : " and la.employee_id = ?";
        Object[] args = onlyEmployee == null ? new Object[0] : new Object[] {onlyEmployee};
        jdbc.query(
                """
                select la.employee_id, la.course_id, la.completed, la.progress_percent,
                       coalesce(la.completion_at::date, la.activity_date)
                from learning_activities la
                where la.employee_id is not null and la.course_id is not null
                  and (la.completed or coalesce(la.progress_percent, 0) > 0)%s
                """.formatted(filter),
                rs -> {
                    UUID emp = rs.getObject(1, UUID.class);
                    Course c = courses.get(rs.getObject(2, UUID.class));
                    if (c == null) {
                        return;
                    }
                    boolean done = rs.getBoolean(3);
                    BigDecimal progress = rs.getBigDecimal(4);
                    double share = done ? 1.0 : Math.min(1.0, progress == null ? 0 : progress.doubleValue() / 100.0);
                    Learning l = out.computeIfAbsent(emp, k -> new Learning());
                    if (done) {
                        if (!l.completedCourses.add(c.id())) {
                            return;
                        }
                        l.completed++;
                    }
                    l.hours += c.hours() * share;
                    for (String s : c.skills()) {
                        l.points.merge(s, c.hours() * share, Double::sum);
                    }
                    Date d = rs.getDate(5);
                    if (d != null) {
                        LocalDate day = d.toLocalDate();
                        if (!day.isAfter(ref) && (l.lastActivity == null || day.isAfter(l.lastActivity))) {
                            l.lastActivity = day;
                        }
                    }
                },
                args);
        jdbc.query(
                "select employee_id, count(*) from certifications where validation_state = 'VALIDATED'"
                        + " and expiry_date >= ?" + (onlyEmployee == null ? "" : " and employee_id = ?")
                        + " group by employee_id",
                rs -> {
                    out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new Learning()).certifications = rs.getInt(2);
                },
                onlyEmployee == null
                        ? new Object[] {Date.valueOf(ref)}
                        : new Object[] {Date.valueOf(ref), onlyEmployee});
        return out;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
