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
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(
        name = "training_approvals",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_training_approvals_request_sequence",
                    columnNames = {"request_id", "sequence_no"})
        })
@Getter
@Setter
@NoArgsConstructor
public class TrainingApproval extends AuditableEntity {

    @NotBlank @Size(max = 32) @Column(nullable = false, unique = true, length = 32)
    private String approvalCode;

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "request_id", nullable = false)
    private TrainingRequest request;

    @NotNull @Positive @Column(nullable = false)
    private Integer sequenceNo;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private AppRole roleCode;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ApprovalDecision decision;

    @NotNull @Column(nullable = false)
    private LocalDate decisionDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approver_user_id")
    private AppUser approver;

    @Size(max = 1000) @Column(name = "decision_comment", length = 1000)
    private String comment;

    private java.time.Instant decidedAt;

    @Size(max = 250) @Column(length = 250)
    private String provenance;
}
