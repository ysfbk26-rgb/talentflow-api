package com.talentflow_api.certifications.domain;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.common.domain.AuditableEntity;
import com.talentflow_api.organization.domain.Employee;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "certifications")
@Getter
@Setter
@NoArgsConstructor
public class Certification extends AuditableEntity {

    @NotBlank @Size(max = 32) @Column(nullable = false, unique = true, length = 32)
    private String certificationCode;

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private Employee employee;

    @NotBlank @Size(max = 250) @Column(nullable = false, length = 250)
    private String name;

    @NotBlank @Size(max = 250) @Column(nullable = false, length = 250)
    private String issuer;

    @NotNull @Column(nullable = false)
    private LocalDate obtainedDate;

    @NotNull @Column(nullable = false)
    private LocalDate expiryDate;

    @Column(nullable = false)
    private boolean roleRelevant;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private CertificationValidationState validationState;

    private Instant validatedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "validated_by_user_id")
    private AppUser validatedBy;

    @jakarta.validation.constraints.Size(max = 1000) @Column(length = 1000)
    private String rejectionReason;

    @NotBlank @Size(max = 500) @Column(nullable = false, length = 500)
    private String evidenceReference;

    @NotNull @PositiveOrZero @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal costEur;

    @NotBlank @Size(max = 3) @Column(nullable = false, length = 3)
    private String currency;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "replaces_certification_id")
    private Certification replaces;

    @OneToMany(mappedBy = "replaces", fetch = FetchType.LAZY)
    private Set<Certification> renewals = new HashSet<>();

    @Size(max = 500) @Column(length = 500)
    private String provenance;
}
