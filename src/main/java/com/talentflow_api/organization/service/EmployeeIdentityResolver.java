package com.talentflow_api.organization.service;

import com.talentflow_api.common.text.Emails;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.domain.EmployeeEmailAlias;
import com.talentflow_api.organization.repository.EmployeeEmailAliasRepository;
import com.talentflow_api.organization.repository.EmployeeRepository;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves a source email to exactly one current employee (FD section 3.3): trimmed, case-insensitive comparison
 * against HR Email K Lx, Email and Client Email, plus historical aliases registered from contract history or
 * movements. Several distinct candidates are ambiguous and never guessed.
 */
@Service
public class EmployeeIdentityResolver {

    private final EmployeeRepository employeeRepository;
    private final EmployeeEmailAliasRepository aliasRepository;

    public EmployeeIdentityResolver(
            EmployeeRepository employeeRepository, EmployeeEmailAliasRepository aliasRepository) {
        this.employeeRepository = employeeRepository;
        this.aliasRepository = aliasRepository;
    }

    /** One snapshot of every current email and alias, for an import that would otherwise resolve row by row. */
    @Transactional(readOnly = true)
    public EmployeeIdentityIndex loadIndex() {
        EmployeeIdentityIndex index = new EmployeeIdentityIndex(employeeRepository.findAll());
        aliasRepository.findAllWithEmployee().forEach(alias -> index.bind(alias.getEmail(), alias.getEmployee()));
        return index;
    }

    @Transactional(readOnly = true)
    public IdentityMatch resolve(String rawEmail) {
        Optional<String> normalized = Emails.normalize(rawEmail);
        if (normalized.isEmpty()) {
            return new IdentityMatch.MissingEmail();
        }
        String email = normalized.get();
        Set<Employee> candidates = new LinkedHashSet<>(employeeRepository.findAllByCurrentEmail(email));
        aliasRepository.findByEmailIgnoreCase(email).stream()
                .map(EmployeeEmailAlias::getEmployee)
                .forEach(candidates::add);
        if (candidates.isEmpty()) {
            return new IdentityMatch.Unmatched(email);
        }
        if (candidates.size() > 1) {
            return new IdentityMatch.Ambiguous(email, candidates.size());
        }
        return new IdentityMatch.Matched(candidates.iterator().next());
    }

    @Transactional(readOnly = true)
    public Optional<Employee> findUnique(String rawEmail) {
        return resolve(rawEmail) instanceof IdentityMatch.Matched(Employee employee)
                ? Optional.of(employee)
                : Optional.empty();
    }
}
