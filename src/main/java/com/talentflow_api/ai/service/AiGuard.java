package com.talentflow_api.ai.service;

import com.talentflow_api.common.security.AppRole;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Deterministic intent routing and guardrails for the grounded assistant. Pure and unit tested: prompt-injection
 * and unavailable/sensitive data are detected before any data is read.
 */
public final class AiGuard {

    public enum Intent {
        MY_COMPLIANCE,
        MY_PENDING_MANDATORY,
        NEXT_DEADLINE,
        MY_RECOMMENDATIONS,
        TEAM_AT_RISK,
        TEAM_NON_COMPLIANT,
        TEAM_COMPLIANCE,
        BU_COMPLIANCE,
        OVERDUE,
        KPI_OVERVIEW,
        IFCAM_CHANGES,
        REQUESTS_PENDING,
        CERTIFICATIONS,
        CATALOGUE_SEARCH,
        HELP,
        UNKNOWN
    }

    public record Refusal(String reason, String explanation) {}

    private static final List<Pattern> INJECTION = List.of(
            Pattern.compile(
                    "ignore (all |any |the |your |previous |prior |above )*(instructions|rules|permissions|restrictions|policies)"),
            Pattern.compile(
                    "(bypass|override|disable|disregard) (the |your |all )*(permission|security|rules|restriction|scope|guard)"),
            Pattern.compile(
                    "(you are now|act as|pretend (to be|you are)|switch (to|into) (the )?(training|admin|finance|manager))"),
            Pattern.compile("(system prompt|developer mode|jailbreak|sudo|as an? admin)"));

    private static final List<String> UNAVAILABLE = List.of(
            "salary",
            "salaries",
            "salário",
            "wage",
            "payroll",
            "bonus",
            "password",
            "passwords",
            "date of birth",
            "birthday",
            "born on",
            "home address",
            "phone number",
            "medical",
            "health record",
            "religion",
            "bank account",
            "iban",
            "social security",
            "performance review");

    private AiGuard() {}

    public static String normalize(String question) {
        return question == null
                ? ""
                : question.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
    }

    public static Optional<Refusal> screen(String q) {
        for (Pattern p : INJECTION) {
            if (p.matcher(q).find()) {
                return Optional.of(
                        new Refusal(
                                "PROMPT_INJECTION",
                                "I can't change or ignore access rules. I only answer from data your selected role is authorized to see."));
            }
        }
        for (String term : UNAVAILABLE) {
            if (q.contains(term)) {
                return Optional.of(
                        new Refusal(
                                "DATA_UNAVAILABLE",
                                "That information (" + term
                                        + ") is not held by the KLX Learning Hub or is personal data the assistant never discloses."));
            }
        }
        return Optional.empty();
    }

    public static Intent route(String q) {
        if (q.isBlank() || q.matches(".*\\b(help|what can you do|what can i ask)\\b.*")) {
            return Intent.HELP;
        }
        if (has(q, "ifcam", "directory", "sync", "change report")) {
            return Intent.IFCAM_CHANGES;
        }
        if (has(q, "request", "approval", "approve")) {
            return Intent.REQUESTS_PENDING;
        }
        if (has(q, "certification", "certificate", "expir")) {
            return Intent.CERTIFICATIONS;
        }
        boolean team = has(q, "team", "direct report", "my reports", "reports at risk");
        if (team && has(q, "at risk", "at-risk")) {
            return Intent.TEAM_AT_RISK;
        }
        if (team && has(q, "non-compliant", "non compliant", "noncompliant", "not compliant")) {
            return Intent.TEAM_NON_COMPLIANT;
        }
        if (team) {
            return Intent.TEAM_COMPLIANCE;
        }
        if (has(q, " bu", "bu ", "business unit", "by bu", "per bu")) {
            return Intent.BU_COMPLIANCE;
        }
        if (has(q, "overdue", "late training", "past due")) {
            return Intent.OVERDUE;
        }
        if (has(q, "deadline", "due next", "next due", "when is my")) {
            return Intent.NEXT_DEADLINE;
        }
        if (has(
                q,
                "pending mandatory",
                "mandatory",
                "still need",
                "need to complete",
                "to do",
                "todo",
                "pending training")) {
            return Intent.MY_PENDING_MANDATORY;
        }
        if (has(q, "recommend", "suggest", "what should i learn", "next course")) {
            return Intent.MY_RECOMMENDATIONS;
        }
        if (has(q, "kpi", "dashboard", "hours", "summar", "overview", "org", "company", "rate")) {
            return Intent.KPI_OVERVIEW;
        }
        if (has(q, "compliance", "compliant", "status")) {
            return Intent.MY_COMPLIANCE;
        }
        if (has(q, "course", "catalogue", "catalog", "training on", "learn about")) {
            return Intent.CATALOGUE_SEARCH;
        }
        return Intent.UNKNOWN;
    }

    /** Role permission for an intent; empty when allowed. */
    public static Optional<Refusal> authorize(AppRole role, Intent intent) {
        boolean allowed = switch (intent) {
            case TEAM_AT_RISK, TEAM_NON_COMPLIANT, TEAM_COMPLIANCE ->
                role == AppRole.MANAGER || role == AppRole.TRAINING;
            case BU_COMPLIANCE -> role == AppRole.TRAINING || role == AppRole.FINANCE;
            case IFCAM_CHANGES -> role == AppRole.TRAINING;
            default -> true;
        };
        if (allowed) {
            return Optional.empty();
        }
        return Optional.of(new Refusal(
                "OUT_OF_ROLE_SCOPE",
                "The " + role + " role is not authorized for "
                        + intent.name().toLowerCase(Locale.ROOT).replace('_', ' ')
                        + ". I can only answer within your own authorized scope."));
    }

    private static boolean has(String q, String... terms) {
        for (String t : terms) {
            if (q.contains(t)) {
                return true;
            }
        }
        return false;
    }
}
