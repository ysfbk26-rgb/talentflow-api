package com.talentflow_api.imports.handler;

import com.talentflow_api.common.text.Emails;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.service.IdentityMatch;

/** Email-only employee resolution for rows whose target table requires an employee. */
final class EmployeeRows {

    private EmployeeRows() {}

    static Employee requireEmployee(
            String rawEmail, ReferenceLookups lookups, com.talentflow_api.imports.service.ImportContext context) {
        String email = Emails.normalizeOrNull(rawEmail);
        return switch (lookups.identity(email, context)) {
            case IdentityMatch.Matched matched -> matched.employee();
            case IdentityMatch.MissingEmail ignored -> throw new InvalidRowException("EmployeeEmail is required");
            case IdentityMatch.Unmatched unmatched ->
                throw new InvalidRowException(
                        ImportDiagnosticCode.UNMATCHED_EMAIL,
                        "Email " + unmatched.normalizedEmail() + " matches no employee");
            case IdentityMatch.Ambiguous ambiguous ->
                throw new InvalidRowException(
                        ImportDiagnosticCode.AMBIGUOUS_EMAIL,
                        "Email " + ambiguous.normalizedEmail() + " matches " + ambiguous.candidates() + " employees");
        };
    }
}
