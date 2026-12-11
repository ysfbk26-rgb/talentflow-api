package com.talentflow_api.ifcam.domain;

import com.talentflow_api.common.domain.AuditableEntity;
import com.talentflow_api.organization.domain.BusinessUnit;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "pifor_applicability_rules")
@Getter
@Setter
@NoArgsConstructor
public class PiforApplicabilityRule extends AuditableEntity {

    @NotNull @Positive @Column(nullable = false, unique = true)
    private Integer priority;

    @NotNull @Column(nullable = false, length = 16)
    private IfcamCategory category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "business_unit_id")
    private BusinessUnit businessUnit;

    @NotBlank @Size(max = 250) @Column(nullable = false, length = 250)
    private String roleRegex;

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "target_group_id", nullable = false)
    private PiforTargetGroup targetGroup;
}
