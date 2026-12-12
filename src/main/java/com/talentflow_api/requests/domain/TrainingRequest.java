package com.talentflow_api.requests.domain;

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
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "training_requests")
@Getter
@Setter
@NoArgsConstructor
public class TrainingRequest extends AuditableEntity {

    @NotBlank @Size(max = 32) @Column(nullable = false, unique = true, length = 32)
    private String requestCode;

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private Employee employee;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id")
    private Course course;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "certification_id")
    private Certification certification;

    @Size(max = 250) @Column(length = 250)
    private String title;

    @NotNull @Column(nullable = false)
    private LocalDate requestDate;

    @NotNull @PositiveOrZero @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal costEur;

    @NotBlank @Size(max = 3) @Column(nullable = false, length = 3)
    private String currency;

    @PositiveOrZero @Column(precision = 12, scale = 4)
    private BigDecimal durationHours;

    @NotBlank @Column(nullable = false, length = 4000)
    private String justification;

    @Size(max = 64) @Column(length = 64)
    private String costCentre;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private RequestState state;

    @Size(max = 250) @Column(length = 250)
    private String provenance;

    @OneToMany(mappedBy = "request", fetch = FetchType.LAZY)
    private List<TrainingApproval> approvals = new ArrayList<>();
}
