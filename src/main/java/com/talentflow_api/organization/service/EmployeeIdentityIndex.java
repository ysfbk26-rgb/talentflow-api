package com.talentflow_api.organization.service;

import com.talentflow_api.common.text.Emails;
import com.talentflow_api.organization.domain.Employee;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * In-memory email and person-reference index for one import. Built from a single read of employees and aliases so a
 * large file does not query identity once per row.
 */
public final class EmployeeIdentityIndex {

    public static final String KEY = "lookup.identityIndex";

    private final Map<String, Set<Employee>> byEmail = new LinkedHashMap<>();
    private final Map<String, Employee> byPersonReference = new LinkedHashMap<>();

    public EmployeeIdentityIndex() {}

    EmployeeIdentityIndex(List<Employee> employees) {
        employees.forEach(this::track);
    }

    public IdentityMatch resolve(String rawEmail) {
        var normalized = Emails.normalize(rawEmail);
        if (normalized.isEmpty()) {
            return new IdentityMatch.MissingEmail();
        }
        String email = normalized.get();
        Set<Employee> candidates = byEmail.getOrDefault(email, Set.of());
        if (candidates.isEmpty()) {
            return new IdentityMatch.Unmatched(email);
        }
        if (candidates.size() > 1) {
            return new IdentityMatch.Ambiguous(email, candidates.size());
        }
        return new IdentityMatch.Matched(candidates.iterator().next());
    }

    public Employee findPerson(String personReference) {
        return personReference == null ? null : byPersonReference.get(personReference);
    }

    /** First current employee matched by any of the already-normalized emails. */
    public Employee firstMatched(List<String> emails) {
        for (String email : emails) {
            if (resolve(email) instanceof IdentityMatch.Matched matched) {
                return matched.employee();
            }
        }
        return null;
    }

    /** Registers a person created or updated during this import so later rows can see them without a query. */
    public void track(Employee employee) {
        if (employee.getPersonReference() != null) {
            byPersonReference.put(employee.getPersonReference(), employee);
        }
        add(employee.getEmailKlx(), employee);
        add(employee.getEmail(), employee);
        add(employee.getClientEmail(), employee);
    }

    /** A historical alias just recorded for this employee. */
    public void bind(String rawEmail, Employee employee) {
        Emails.normalize(rawEmail).ifPresent(email -> add(email, employee));
    }

    private void add(String rawEmail, Employee employee) {
        Emails.normalize(rawEmail)
                .ifPresent(email -> byEmail.computeIfAbsent(email, ignored -> new LinkedHashSet<>())
                        .add(employee));
    }
}
