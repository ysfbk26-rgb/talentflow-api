package com.talentflow_api.ifcam.domain;

import com.talentflow_api.common.domain.AuditableEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "pifor_target_groups")
@Getter
@Setter
@NoArgsConstructor
public class PiforTargetGroup extends AuditableEntity {

    @NotNull @Column(nullable = false, length = 16)
    private IfcamCategory category;

    @NotBlank @Size(max = 128) @Column(nullable = false, unique = true, length = 128)
    private String name;

    @OneToMany(mappedBy = "targetGroup", fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder")
    private List<PiforTargetGroupCode> codes = new ArrayList<>();
}
