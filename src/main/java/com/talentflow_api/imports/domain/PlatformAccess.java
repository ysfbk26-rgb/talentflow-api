package com.talentflow_api.imports.domain;

import com.talentflow_api.catalogue.domain.LearningProvider;
import com.talentflow_api.common.domain.AuditableEntity;
import com.talentflow_api.organization.domain.Employee;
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
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(
        name = "platform_accesses",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_platform_accesses_employee_provider",
                    columnNames = {"employee_id", "provider_id"})
        })
@Getter
@Setter
@NoArgsConstructor
public class PlatformAccess extends AuditableEntity {

    @NotBlank @Size(max = 32) @Column(nullable = false, unique = true, length = 32)
    private String accessCode;

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private Employee employee;

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "provider_id", nullable = false)
    private LearningProvider provider;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private PlatformAccessState state;

    private LocalDate renewalDate;

    @Size(max = 250) @Column(length = 250)
    private String provenance;
}
