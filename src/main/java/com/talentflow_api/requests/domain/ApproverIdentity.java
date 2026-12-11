package com.talentflow_api.requests.domain;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.common.domain.AuditableEntity;
import com.talentflow_api.common.security.AppRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(
        name = "approver_identities",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_approver_identities_role_user",
                    columnNames = {"role_code", "user_id"})
        })
@Getter
@Setter
@NoArgsConstructor
public class ApproverIdentity extends AuditableEntity {

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private AppRole roleCode;

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(nullable = false)
    private boolean active = true;
}
