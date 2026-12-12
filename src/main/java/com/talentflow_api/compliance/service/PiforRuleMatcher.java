package com.talentflow_api.compliance.service;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * PIFOR applicability (section 3.9): ascending priority, exact category and primary BU ("*" = any BU), RoleRegex
 * applied case-insensitively to the HR role (missing role = empty text); the first match wins.
 */
public final class PiforRuleMatcher {

    public record Rule(
            int priority,
            String category,
            String businessUnit,
            String roleRegex,
            String targetGroup,
            List<String> codes) {

        /** Codes trimmed, deduplicated and sorted. */
        public List<String> normalizedCodes() {
            TreeSet<String> set = new TreeSet<>();
            for (String code : codes) {
                for (String token : code.split("\\|")) {
                    if (!token.isBlank()) {
                        set.add(token.strip());
                    }
                }
            }
            return List.copyOf(set);
        }
    }

    private record Compiled(Rule rule, Pattern pattern) {}

    private final List<Compiled> rules;

    public PiforRuleMatcher(List<Rule> rules) {
        this.rules = rules.stream()
                .sorted(Comparator.comparingInt(Rule::priority))
                .map(rule -> new Compiled(rule, Pattern.compile(rule.roleRegex(), Pattern.CASE_INSENSITIVE)))
                .toList();
    }

    public Optional<Rule> match(String category, String primaryBusinessUnit, String hrRole) {
        String role = hrRole == null ? "" : hrRole;
        for (Compiled compiled : rules) {
            Rule rule = compiled.rule();
            if (!rule.category().equals(category)) {
                continue;
            }
            if (rule.businessUnit() != null && !rule.businessUnit().equals(primaryBusinessUnit)) {
                continue;
            }
            if (compiled.pattern().matcher(role).find()) {
                return Optional.of(rule);
            }
        }
        return Optional.empty();
    }
}
