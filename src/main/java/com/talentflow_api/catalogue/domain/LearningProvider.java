package com.talentflow_api.catalogue.domain;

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
@Table(name = "learning_providers")
@Getter
@Setter
@NoArgsConstructor
public class LearningProvider extends AuditableEntity {

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, unique = true, length = 40)
    private ProviderCode code;

    @NotBlank @Size(max = 128) @Column(nullable = false, length = 128)
    private String name;
}
