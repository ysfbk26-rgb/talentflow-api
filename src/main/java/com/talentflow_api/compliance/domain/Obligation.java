package com.talentflow_api.compliance.domain;

import com.talentflow_api.catalogue.domain.Course;
import com.talentflow_api.certifications.domain.Certification;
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
@Table(name = "obligations")
@Getter
@Setter
@NoArgsConstructor
public class Obligation extends AuditableEntity {

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private Employee employee;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ObligationKind kind;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id")
    private Course course;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "certification_id")
    private Certification certification;

    @Size(max = 32) @Column(length = 32)
    private String piforCode;

    private LocalDate targetDate;

    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private ComplianceStatus complianceStatus;

    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private TrainingStatus trainingStatus;

    private Boolean completedLate;

    private LocalDate referenceDate;

    private Instant calculatedAt;
}
