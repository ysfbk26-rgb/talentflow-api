package com.talentflow_api.requests.service;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.common.audit.AuditRecord;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.requests.domain.ApproverIdentity;
import com.talentflow_api.requests.repository.ApproverIdentityRepository;
import com.talentflow_api.requests.service.RequestDtos.ApproverDto;
import com.talentflow_api.requests.service.RequestDtos.ApproverRoleDto;
import com.talentflow_api.requests.service.RequestDtos.ApproverUpdate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Training alone configures the approver identity behind each fixed approval role (section 2.9). */
@Service
public class ApproverConfigService {

    private static final List<AppRole> STAGES = List.of(AppRole.MANAGER, AppRole.TRAINING, AppRole.FINANCE);

    private final JdbcTemplate jdbc;
    private final ApproverIdentityRepository identities;
    private final AppUserRepository users;
    private final AuditTrail auditTrail;

    public ApproverConfigService(
            JdbcTemplate jdbc, ApproverIdentityRepository identities, AppUserRepository users, AuditTrail auditTrail) {
        this.jdbc = jdbc;
        this.identities = identities;
        this.users = users;
        this.auditTrail = auditTrail;
    }

    @Transactional(readOnly = true)
    public List<ApproverRoleDto> list() {
        return STAGES.stream()
                .map(role -> new ApproverRoleDto(
                        role.name(),
                        STAGES.indexOf(role) + 1,
                        role == AppRole.FINANCE,
                        switch (role) {
                            case MANAGER ->
                                "The requester's HR manager; a configured approver can also act as delegate.";
                            case TRAINING -> "Any TRAINING user unless an approver is configured.";
                            default -> "Any FINANCE user unless an approver is configured (paid requests only).";
                        },
                        approvers(role, true)))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ApproverDto> candidates(AppRole role) {
        return jdbc.query(
                "select u.id, u.email, e.id, e.full_name, true from user_roles ur join roles ro on ro.id = ur.role_id"
                        + " join app_users u on u.id = ur.user_id left join employees e on e.id = "
                        + ApproverDirectory.USER_EMPLOYEE + " where ro.code = ? and u.enabled order by u.email",
                (rs, i) -> new ApproverDto(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        rs.getObject(3, UUID.class),
                        rs.getString(4),
                        rs.getBoolean(5)),
                role.name());
    }

    private List<ApproverDto> approvers(AppRole role, boolean activeOnly) {
        return jdbc.query(
                "select u.id, u.email, e.id, e.full_name, ai.active from approver_identities ai"
                        + " join app_users u on u.id = ai.user_id left join employees e on e.id = "
                        + ApproverDirectory.USER_EMPLOYEE + " where ai.role_code = ?"
                        + (activeOnly ? " and ai.active" : "") + " order by u.email",
                (rs, i) -> new ApproverDto(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        rs.getObject(3, UUID.class),
                        rs.getString(4),
                        rs.getBoolean(5)),
                role.name());
    }

    @Transactional
    public List<ApproverRoleDto> update(AppRole role, ApproverUpdate body, String actorRole) {
        if (!STAGES.contains(role)) {
            throw new DomainException(
                    "invalid-role", HttpStatus.BAD_REQUEST, "Approver roles are MANAGER, TRAINING, FINANCE");
        }
        AppUser user = resolve(body);
        List<ApproverDto> before = approvers(role, true);
        for (ApproverIdentity existing : identities.findByRoleCodeAndActiveTrue(role)) {
            if (!existing.getUser().getId().equals(user.getId())) {
                existing.setActive(false);
                identities.save(existing);
            }
        }
        ApproverIdentity identity = identities.findAll().stream()
                .filter(i -> i.getRoleCode() == role && i.getUser().getId().equals(user.getId()))
                .findFirst()
                .orElseGet(() -> {
                    ApproverIdentity created = new ApproverIdentity();
                    created.setRoleCode(role);
                    created.setUser(user);
                    return created;
                });
        identity.setActive(true);
        identities.saveAndFlush(identity);
        Map<String, Object> beforeState = new HashMap<>();
        beforeState.put("approvers", before.stream().map(ApproverDto::email).toList());
        Map<String, Object> after = new HashMap<>();
        after.put("approvers", List.of(user.getEmail()));
        auditTrail.record(new AuditRecord(
                "APPROVER_CONFIG_UPDATED",
                "ApproverIdentity",
                role.name(),
                actorRole,
                beforeState,
                after,
                null,
                null,
                role + " approver set to " + user.getEmail()));
        return list();
    }

    private AppUser resolve(ApproverUpdate body) {
        if (body.userId() != null) {
            return users.findById(body.userId())
                    .orElseThrow(() -> new ResourceNotFoundException("User", body.userId()));
        }
        if (body.employeeId() != null) {
            List<UUID> ids = jdbc.queryForList(
                    "select u.id from app_users u where " + ApproverDirectory.USER_EMPLOYEE + " = ?",
                    UUID.class,
                    body.employeeId());
            if (ids.isEmpty()) {
                throw new DomainException(
                        "approver-has-no-account",
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "That employee has no application account and cannot act as an approver");
            }
            return users.findById(ids.getFirst()).orElseThrow();
        }
        if (body.email() != null && !body.email().isBlank()) {
            return users.findByEmailIgnoreCase(body.email().strip())
                    .orElseThrow(() -> new DomainException(
                            "approver-has-no-account",
                            HttpStatus.UNPROCESSABLE_CONTENT,
                            "No application account exists for " + body.email()));
        }
        throw new DomainException("approver-required", HttpStatus.BAD_REQUEST, "Provide userId, employeeId or email");
    }
}
