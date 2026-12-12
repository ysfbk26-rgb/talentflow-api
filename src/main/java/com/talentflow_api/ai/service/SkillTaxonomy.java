package com.talentflow_api.ai.service;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Deterministic skill taxonomy for future mode. The datasets have no skill columns, so skills are read from what people
 * learned: each catalogue course is tagged with the skills its title speaks about (English, French and Portuguese
 * keywords). Job titles are grouped into families, and each family and target role has a skill blueprint.
 */
final class SkillTaxonomy {

    private SkillTaxonomy() {}

    record Skill(String id, String label, int hue, List<String> keywords) {}

    record Family(String id, String label, List<String> required) {}

    record Role(String id, String label, String jobTitle, List<String> synonyms, Map<String, Double> blueprint) {}

    static final List<Skill> SKILLS = List.of(
            new Skill(
                    "ai",
                    "AI and GenAI",
                    280,
                    List.of(
                            " ai ",
                            " ai-",
                            " ia ",
                            "genai",
                            "gen ai",
                            "generative",
                            "copilot",
                            "prompt",
                            "agentic",
                            "agent",
                            "machine learning",
                            "llm",
                            "chatgpt",
                            "intelligence artificielle",
                            "inteligencia artificial",
                            "artificial intelligence")),
            new Skill(
                    "cloud",
                    "Cloud and DevOps",
                    200,
                    List.of(
                            "docker",
                            "kubernetes",
                            "minikube",
                            "devops",
                            "github actions",
                            "ci/cd",
                            "azure",
                            "aws",
                            "cloud",
                            "terraform",
                            "linux",
                            " git ",
                            "github",
                            "container",
                            "deploy",
                            "infrastructure")),
            new Skill(
                    "code",
                    "Software engineering",
                    225,
                    List.of(
                            "java",
                            "spring",
                            "microservice",
                            "javascript",
                            "typescript",
                            "angular",
                            "react",
                            "python",
                            "c#",
                            ".net",
                            " api",
                            "programming",
                            "software",
                            " code",
                            "coding",
                            "cobol",
                            "mainframe",
                            "html",
                            "css",
                            "node",
                            "developer",
                            "design pattern",
                            "clean code",
                            "refactor")),
            new Skill(
                    "quality",
                    "Testing and quality",
                    165,
                    List.of(" test", "selenium", " qa", "quality", "cypress", "junit", "playwright")),
            new Skill(
                    "data",
                    "Data and analytics",
                    185,
                    List.of(
                            "sql",
                            "power bi",
                            "data model",
                            "data analy",
                            "excel",
                            "analytics",
                            "dashboard",
                            "power query",
                            "tableau",
                            "statistic",
                            "dados",
                            "donnees",
                            "data engineer",
                            "data prep",
                            "big data",
                            "analista")),
            new Skill(
                    "lead",
                    "Leadership and people",
                    40,
                    List.of(
                            "leader",
                            "leadership",
                            "new manager",
                            "people manag",
                            "managing people",
                            "managing team",
                            "manageri",
                            "coaching",
                            "feedback",
                            "team ",
                            "motivat",
                            "delegat",
                            "lideranca",
                            "equipe",
                            "courage",
                            "organizational",
                            "people",
                            "hiring",
                            "one-on-one",
                            "mentor")),
            new Skill(
                    "delivery",
                    "Projects and agile",
                    20,
                    List.of(
                            "project",
                            "projet",
                            "projeto",
                            "scrum",
                            "agile",
                            "kanban",
                            "budget",
                            "schedule",
                            "portfolio",
                            "program ",
                            "programs",
                            "stakeholder",
                            "planning",
                            "jira",
                            "product owner",
                            "roadmap",
                            "prioritiz",
                            "use case")),
            new Skill(
                    "comms",
                    "Communication and mindset",
                    330,
                    List.of(
                            "communicat",
                            "comunica",
                            "listen",
                            "escutar",
                            "negotiat",
                            "presentation",
                            "time management",
                            "gestao de tempo",
                            "productivity",
                            "writing",
                            "career",
                            "interview",
                            "emotional",
                            "empathy",
                            "influence",
                            "creativ",
                            "role play",
                            "storytelling",
                            "mindset",
                            "resilien",
                            "habilidades")),
            new Skill(
                    "security",
                    "Cybersecurity",
                    0,
                    List.of(
                            "cyber",
                            "security",
                            "securite",
                            "seguranca",
                            "surfclean",
                            "phishing",
                            "pci",
                            "incident response",
                            "rgpd",
                            "gdpr",
                            "data classification",
                            "password",
                            "protection des donnees")),
            new Skill(
                    "ethics",
                    "Ethics and compliance",
                    50,
                    List.of(
                            "sanction",
                            "fraud",
                            "fraude",
                            "corruption",
                            "ethic",
                            "ethique",
                            "conflit d",
                            "conflict of interest",
                            "compliance",
                            "conformite",
                            "money laundering",
                            "blanchiment",
                            "kyc",
                            "deontolog",
                            "societal",
                            "regulation",
                            "regulatory",
                            "csr",
                            "sustainab",
                            "durable")));

    static final List<Family> FAMILIES = List.of(
            new Family("engineering", "Engineering", List.of("code", "cloud", "quality", "ai")),
            new Family("data", "Data", List.of("data", "code", "ai", "cloud")),
            new Family("quality", "Quality", List.of("quality", "code", "cloud")),
            new Family("operations", "Operations", List.of("cloud", "security", "data", "comms")),
            new Family("leadership", "Leadership and delivery", List.of("lead", "delivery", "comms", "ai")),
            new Family("business", "Business and consulting", List.of("delivery", "data", "comms", "ai")),
            new Family("support", "Support functions", List.of("comms", "data", "ai", "ethics")),
            new Family("other", "No job title yet", List.of("comms", "ai")));

    static final List<Role> ROLES = List.of(
            role(
                    "team-lead",
                    "Team Lead",
                    "Team Lead",
                    List.of(
                            "team lead",
                            "team leader",
                            "lead a team",
                            "lead my team",
                            "chef d'equipe",
                            "people manager",
                            "manage a team",
                            "manager"),
                    Map.of("lead", 1.0, "comms", 0.8, "delivery", 0.7, "ai", 0.4, "ethics", 0.3)),
            role(
                    "tech-lead",
                    "Tech Lead",
                    "Tech Lead",
                    List.of("tech lead", "technical lead", "lead developer", "lead dev"),
                    Map.of("code", 1.0, "lead", 0.7, "cloud", 0.6, "quality", 0.5, "ai", 0.4)),
            role(
                    "architect",
                    "Solution Architect",
                    "Solution Architect",
                    List.of("architect", "architecture"),
                    Map.of("code", 0.9, "cloud", 0.9, "security", 0.6, "ai", 0.5, "comms", 0.4)),
            role(
                    "project-manager",
                    "Project Manager",
                    "Project Manager",
                    List.of("project manager", "chef de projet", "project lead", "pm ", "delivery manager"),
                    Map.of("delivery", 1.0, "comms", 0.8, "lead", 0.6, "data", 0.4, "ai", 0.3)),
            role(
                    "scrum-master",
                    "Scrum Master",
                    "Scrum Master",
                    List.of("scrum master", "agile coach", "scrum"),
                    Map.of("delivery", 1.0, "comms", 0.8, "lead", 0.5, "ai", 0.3)),
            role(
                    "product-owner",
                    "Product Owner",
                    "Product Owner",
                    List.of("product owner", "product manager", "product"),
                    Map.of("delivery", 0.9, "comms", 0.7, "data", 0.6, "ai", 0.5)),
            role(
                    "ai-specialist",
                    "AI specialist",
                    "IA gen specialist",
                    List.of(
                            "ai specialist",
                            "genai",
                            "gen ai",
                            "machine learning",
                            " ml ",
                            "prompt",
                            "ai engineer",
                            "data scientist",
                            " ai",
                            "artificial intelligence",
                            "ia gen"),
                    Map.of("ai", 1.0, "data", 0.7, "code", 0.6, "ethics", 0.3)),
            role(
                    "data-engineer",
                    "Data Engineer",
                    "Data Engineer",
                    List.of("data engineer", "data pipeline", "etl"),
                    Map.of("data", 1.0, "code", 0.7, "cloud", 0.6, "ai", 0.4)),
            role(
                    "data-analyst",
                    "Data Analyst",
                    "Data Analyst",
                    List.of("data analyst", "analytics", "power bi", "bi ", "reporting", "data"),
                    Map.of("data", 1.0, "ai", 0.5, "comms", 0.5, "delivery", 0.3)),
            role(
                    "devops",
                    "DevOps engineer",
                    "DEVOPS engineer",
                    List.of("devops", "cloud", "sre", "kubernetes", "platform engineer", "devsecops"),
                    Map.of("cloud", 1.0, "code", 0.6, "security", 0.6, "quality", 0.4)),
            role(
                    "security",
                    "Security specialist",
                    "Security Specialist",
                    List.of("security", "cyber", "secops"),
                    Map.of("security", 1.0, "cloud", 0.6, "ethics", 0.6, "code", 0.3)),
            role(
                    "qa-automation",
                    "QA automation engineer",
                    "QA automation engineer",
                    List.of("qa", "test automation", "automation engineer", "tester", "quality", "test lead"),
                    Map.of("quality", 1.0, "code", 0.7, "cloud", 0.4, "ai", 0.3)),
            role(
                    "fullstack",
                    "Fullstack developer",
                    "Developer Fullstack",
                    List.of(
                            "fullstack",
                            "full stack",
                            "full-stack",
                            "frontend",
                            "front end",
                            "backend",
                            "developer",
                            "developpeur",
                            "programmer",
                            "engineer"),
                    Map.of("code", 1.0, "cloud", 0.6, "quality", 0.5, "ai", 0.4)),
            role(
                    "business-analyst",
                    "Business Analyst",
                    "Business Analyst",
                    List.of("business analyst", "functional analyst", "analyst", "consultant"),
                    Map.of("delivery", 0.8, "data", 0.8, "comms", 0.7, "ai", 0.4)));

    private static final Pattern NOISE = Pattern.compile(
            "^(rep \\d|resources|what to know|delete|welcome|where to learn|linkedin learning - tool|introduction$|conclusion"
                    + "|next steps|quiz|course overview|list of |legal and policy reference)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern NON_ENGLISH = Pattern.compile(
            "(cao|coes|fundamentos|\\bcomo\\b|artigo|\\bpara\\b|\\bdos\\b|\\bdas\\b|habilidades|competencias|lideranca"
                    + "|\\bvotre\\b|\\bvos\\b|\\bles\\b|\\bdes\\b|\\bdu\\b|\\bla\\b|\\bpour\\b|oser|examen)");

    private static final Pattern SMALL = Pattern.compile(
            "^(role play|practice role play|challenge|solution|tips|article|artigo|quiz)", Pattern.CASE_INSENSITIVE);

    private static Role role(String id, String label, String jobTitle, List<String> syn, Map<String, Double> bp) {
        return new Role(id, label, jobTitle, syn, bp);
    }

    static Optional<Skill> skill(String id) {
        return SKILLS.stream().filter(s -> s.id().equals(id)).findFirst();
    }

    static String label(String skillId) {
        return skill(skillId).map(Skill::label).orElse(skillId);
    }

    /** The skill as it reads inside a sentence: "cloud and DevOps", "AI and GenAI". */
    static String phrase(String skillId) {
        return label(skillId)
                .toLowerCase(Locale.ROOT)
                .replace("devops", "DevOps")
                .replace("ai and genai", "AI and GenAI");
    }

    static Family family(String familyId) {
        return FAMILIES.stream()
                .filter(f -> f.id().equals(familyId))
                .findFirst()
                .orElse(FAMILIES.getLast());
    }

    /** Lower case, accents removed, padded with spaces so " ai " style keywords match at the edges. */
    static String norm(String s) {
        if (s == null) {
            return " ";
        }
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        n = n.toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("[\\s:;,()\\[\\]/|]+", " ");
        return " " + n.trim() + " ";
    }

    static boolean isNoise(String title) {
        return title == null || title.isBlank() || NOISE.matcher(title.trim()).find();
    }

    static boolean looksEnglish(String title) {
        return !NON_ENGLISH.matcher(norm(title)).find();
    }

    /** Skills a course teaches, best match first. IFCAM courses with no keyword are compliance courses. */
    static List<String> classify(String title, String providerCode) {
        String t = norm(title);
        List<String> out = new ArrayList<>();
        for (Skill s : SKILLS) {
            for (String k : s.keywords()) {
                if (t.contains(k)) {
                    out.add(s.id());
                    break;
                }
            }
        }
        // "conflict of interest" is ethics, not the communication skill of handling conflict
        if (out.contains("ethics")) {
            out.remove("comms");
        }
        if (out.isEmpty() && "IFCAM".equals(providerCode)) {
            out.add("ethics");
        }
        return out;
    }

    /** Hours to finish a course. LinkedIn has no duration in the catalogue, so it is estimated from the title. */
    static double hours(String providerCode, String title, BigDecimal duration) {
        if (duration != null && duration.signum() > 0) {
            return duration.doubleValue();
        }
        String t = title == null ? "" : title.trim();
        if (SMALL.matcher(t).find()) {
            return 0.25;
        }
        String n = norm(t);
        if (n.contains("professional certificate") || n.contains("deep dive") || n.contains("essential training")) {
            return 3.0;
        }
        return "IFCAM".equals(providerCode) ? 0.75 : 1.25;
    }

    static boolean hoursEstimated(BigDecimal duration) {
        return duration == null || duration.signum() <= 0;
    }

    static String familyOf(String jobTitle) {
        String t = norm(jobTitle);
        if (t.isBlank()) {
            return "other";
        }
        if (anyOf(
                t,
                "team lead",
                "project manager",
                "tech lead",
                "head",
                "director",
                "delivery manager",
                "scrum master",
                "project management officer",
                "deputy",
                "run manager",
                "incident manager",
                "test manager",
                "release",
                "portfolio manager",
                "product owner",
                "prm")) {
            return "leadership";
        }
        if (anyOf(t, "data engineer", "data analyst", "dba", "talend", "ia gen")) {
            return "data";
        }
        if (anyOf(t, "qa", "tester", "test lead")) {
            return "quality";
        }
        if (anyOf(t, "developer", "architect", "ux", "designer")) {
            return "engineering";
        }
        if (anyOf(
                t,
                "admin",
                "support",
                "ops",
                "devops",
                "devsecops",
                "integrat",
                "cloud",
                "network",
                "infrastructure",
                "security specialist",
                "technician")) {
            return "operations";
        }
        if (anyOf(t, "business analyst", "consultant", "technical analyst")) {
            return "business";
        }
        return "support";
    }

    /** The role the goal speaks about: the longest synonym that matches wins ("tech lead" beats "lead"). */
    static Optional<Role> roleFor(String goal) {
        String g = norm(goal);
        Role best = null;
        int bestLen = 0;
        for (Role r : ROLES) {
            for (String s : r.synonyms()) {
                if (g.contains(s) && s.trim().length() > bestLen) {
                    best = r;
                    bestLen = s.trim().length();
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /** Skills named directly in a goal ("get better at Docker and SQL"). */
    static Set<String> skillsIn(String goal) {
        return new LinkedHashSet<>(classify(goal, null));
    }

    private static boolean anyOf(String text, String... needles) {
        for (String n : needles) {
            if (text.contains(n)) {
                return true;
            }
        }
        return false;
    }
}
