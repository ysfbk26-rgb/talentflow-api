package com.talentflow_api.config.domain;

import com.talentflow_api.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "business_parameters")
@Getter
@Setter
@NoArgsConstructor
public class BusinessParameter extends AuditableEntity {

    @NotBlank @Size(max = 128) @Column(nullable = false, unique = true, length = 128)
    private String paramKey;

    @NotNull @Column(nullable = false, length = 4000)
    private String paramValue;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ParameterValueType valueType;

    @NotBlank @Size(max = 500) @Column(nullable = false, length = 500)
    private String description;
}
