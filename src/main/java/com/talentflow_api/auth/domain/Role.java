package com.talentflow_api.auth.domain;

import com.talentflow_api.common.domain.AuditableEntity;
import com.talentflow_api.common.security.AppRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "roles")
@Getter
@Setter
@NoArgsConstructor
public class Role extends AuditableEntity {

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, unique = true, length = 40)
    private AppRole code;

    @NotNull @Size(max = 255) @Column(nullable = false, length = 255)
    private String description;
}
