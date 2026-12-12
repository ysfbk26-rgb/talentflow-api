package com.talentflow_api.compliance.service;

import com.talentflow_api.organization.service.EmployeeScope;
import java.util.List;

/** Translates an {@link EmployeeScope} into a SQL predicate over the employees alias {@code e}. */
final class ComplianceScope {

    private ComplianceScope() {}

    static String clause(EmployeeScope scope, List<Object> args) {
        return switch (scope) {
            case EmployeeScope.All ignored -> "true";
            case EmployeeScope.Self self -> {
                args.add(self.employeeId());
                yield "e.id = ?";
            }
            case EmployeeScope.Team team -> {
                args.add(team.managerId());
                args.add(team.managerId());
                yield "(e.id = ? or e.manager_id = ?)";
            }
            case EmployeeScope.Nobody ignored -> "false";
        };
    }

    static String label(EmployeeScope scope) {
        return switch (scope) {
            case EmployeeScope.All ignored -> "ORGANIZATION";
            case EmployeeScope.Self ignored -> "SELF";
            case EmployeeScope.Team ignored -> "TEAM";
            case EmployeeScope.Nobody ignored -> "NONE";
        };
    }
}
