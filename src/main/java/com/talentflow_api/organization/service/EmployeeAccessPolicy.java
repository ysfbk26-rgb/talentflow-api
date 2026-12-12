package com.talentflow_api.organization.service;

import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.organization.domain.Employee;
import org.springframework.stereotype.Component;

/**
 * Role scoping for employee data. The session's employee is resolved from its email with the same email-only
 * identity rule as imports; only resolved HR manager links grant team access.
 */
@Component
public class EmployeeAccessPolicy {

    private final EmployeeIdentityResolver identityResolver;

    public EmployeeAccessPolicy(EmployeeIdentityResolver identityResolver) {
        this.identityResolver = identityResolver;
    }

    public EmployeeScope scopeFor(CurrentUser user) {
        return switch (user.role()) {
            case TRAINING, FINANCE -> new EmployeeScope.All();
            case MANAGER ->
                identityResolver
                        .findUnique(user.email())
                        .<EmployeeScope>map(employee -> new EmployeeScope.Team(employee.getId()))
                        .orElseGet(EmployeeScope.Nobody::new);
            case EMPLOYEE ->
                identityResolver
                        .findUnique(user.email())
                        .<EmployeeScope>map(employee -> new EmployeeScope.Self(employee.getId()))
                        .orElseGet(EmployeeScope.Nobody::new);
        };
    }

    public static boolean allows(EmployeeScope scope, Employee employee) {
        return switch (scope) {
            case EmployeeScope.All ignored -> true;
            case EmployeeScope.Self self -> self.employeeId().equals(employee.getId());
            case EmployeeScope.Team team ->
                team.managerId().equals(employee.getId())
                        || (employee.getManager() != null
                                && team.managerId().equals(employee.getManager().getId()));
            case EmployeeScope.Nobody ignored -> false;
        };
    }
}
