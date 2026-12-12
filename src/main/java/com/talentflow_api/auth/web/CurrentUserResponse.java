package com.talentflow_api.auth.web;

import com.talentflow_api.common.security.AppRole;
import java.util.List;
import java.util.UUID;

/**
 * Current session profile.
 *
 * @param role the single role selected at login; the only role whose permissions apply
 * @param assignedRoles every role the account may select at login (informational, never combined)
 * @param employee the HR employee linked to the account, when one is resolved
 */
public record CurrentUserResponse(
        UUID id, String email, AppRole role, List<AppRole> assignedRoles, LinkedEmployee employee) {

    public record LinkedEmployee(
            UUID id,
            String fullName,
            String jobTitle,
            String businessUnit,
            UUID managerId,
            String managerName,
            boolean active) {}
}
