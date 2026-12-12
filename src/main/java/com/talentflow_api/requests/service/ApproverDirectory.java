package com.talentflow_api.requests.service;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Resolves configured approver identities and the employees that should be notified for a stage. */
@Component
public class ApproverDirectory {

    /** Employee linked to an app user: explicit link, else unique current-email match. */
    static final String USER_EMPLOYEE =
            "coalesce(u.employee_id, (select e2.id from employees e2 where lower(e2.email_klx) ="
                    + " lower(u.email) or lower(e2.email) = lower(u.email) or lower(e2.client_email) = lower(u.email)"
                    + " order by e2.id limit 1))";

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public ApproverDirectory(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    public Optional<AppUser> appUser(CurrentUser user) {
        return users.findById(user.id()).or(() -> users.findByEmailIgnoreCase(user.email()));
    }

    public List<UUID> configuredUserIds(AppRole role) {
        return jdbc.queryForList(
                "select user_id from approver_identities where role_code = ? and active", UUID.class, role.name());
    }

    /** Whether the user may act for a TRAINING/FINANCE stage, or as a configured MANAGER-stage delegate. */
    public boolean isConfigured(AppRole role, Optional<AppUser> user) {
        return user.isPresent() && configuredUserIds(role).contains(user.get().getId());
    }

    /** TRAINING / FINANCE: any holder of the role unless Training configured explicit approvers. */
    public boolean mayActForCentralStage(AppRole role, Optional<AppUser> user) {
        List<UUID> configured = configuredUserIds(role);
        return configured.isEmpty()
                || (user.isPresent() && configured.contains(user.get().getId()));
    }

    /** Employees to notify when a request reaches {@code stage}. */
    public Set<UUID> stageRecipients(AppRole stage, UUID requesterManagerId) {
        Set<UUID> result = new LinkedHashSet<>();
        if (stage == AppRole.MANAGER && requesterManagerId != null) {
            result.add(requesterManagerId);
        }
        List<UUID> configured = jdbc.queryForList(
                "select " + USER_EMPLOYEE + " from approver_identities ai join app_users u on u.id = ai.user_id"
                        + " where ai.role_code = ? and ai.active",
                UUID.class,
                stage.name());
        configured.stream().filter(id -> id != null).forEach(result::add);
        if (stage != AppRole.MANAGER && configured.isEmpty()) {
            jdbc
                    .queryForList(
                            "select " + USER_EMPLOYEE + " from user_roles ur join roles ro on ro.id = ur.role_id"
                                    + " join app_users u on u.id = ur.user_id where ro.code = ? and u.enabled",
                            UUID.class,
                            stage.name())
                    .stream()
                    .filter(id -> id != null)
                    .forEach(result::add);
        }
        return result;
    }
}
