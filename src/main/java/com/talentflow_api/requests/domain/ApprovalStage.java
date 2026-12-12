package com.talentflow_api.requests.domain;

import com.talentflow_api.common.domain.AuditableEntity;
import com.talentflow_api.common.security.AppRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "approval_stages")
@Getter
@Setter
@NoArgsConstructor
public class ApprovalStage extends AuditableEntity {

    @NotNull @Positive @Column(nullable = false, unique = true)
    private Integer sequenceNo;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, unique = true, length = 40)
    private AppRole roleCode;

    @Column(nullable = false)
    private boolean paidOnly;
}
