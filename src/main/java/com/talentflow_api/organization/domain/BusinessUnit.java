package com.talentflow_api.organization.domain;

import com.talentflow_api.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "business_units")
@Getter
@Setter
@NoArgsConstructor
public class BusinessUnit extends AuditableEntity {

    @NotBlank @Size(max = 128) @Column(nullable = false, unique = true, length = 128)
    private String canonicalName;

    @NotBlank @Size(max = 64) @Column(nullable = false, unique = true, length = 64)
    private String ifcamStructureExternalId;

    @Column(nullable = false)
    private boolean supported = true;
}
