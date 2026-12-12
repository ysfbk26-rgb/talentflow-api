package com.talentflow_api.requests.domain;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.catalogue.domain.Course;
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
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "training_assignments")
@Getter
@Setter
@NoArgsConstructor
public class TrainingAssignment extends AuditableEntity {

    @NotBlank @Size(max = 32) @Column(nullable = false, unique = true, length = 32)
    private String assignmentCode;

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private Employee employee;

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private AssignmentType assignmentType;

    @NotNull @Column(nullable = false)
    private LocalDate assignedDate;

    private LocalDate targetDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_by_user_id")
    private AppUser assignedBy;

    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private RecommendationResponse recommendationResponse;

    @Size(max = 250) @Column(length = 250)
    private String provenance;
}
