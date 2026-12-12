package com.talentflow_api.compliance.domain;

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
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "employee_compliance_statuses")
@Getter
@Setter
@NoArgsConstructor
public class EmployeeComplianceStatus extends AuditableEntity {

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false, unique = true)
    private Employee employee;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private EmployeeComplianceState status;

    @Size(max = 500) @Column(length = 500)
    private String eligibilityDiagnostic;

    @NotNull @Column(nullable = false)
    private LocalDate referenceDate;

    @NotNull @Column(nullable = false)
    private Instant calculatedAt;
}
