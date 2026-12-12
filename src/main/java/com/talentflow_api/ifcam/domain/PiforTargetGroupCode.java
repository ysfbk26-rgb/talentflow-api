package com.talentflow_api.ifcam.domain;

import com.talentflow_api.common.domain.IdentifiableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
        name = "pifor_target_group_codes",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_pifor_group_code",
                    columnNames = {"target_group_id", "pifor_code_id"})
        })
@Getter
@Setter
@NoArgsConstructor
public class PiforTargetGroupCode extends IdentifiableEntity {

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "target_group_id", nullable = false)
    private PiforTargetGroup targetGroup;

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pifor_code_id", nullable = false)
    private PiforCode piforCode;

    @Column(nullable = false)
    private int sortOrder;
}
