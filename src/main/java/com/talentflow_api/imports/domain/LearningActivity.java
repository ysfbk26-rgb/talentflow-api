package com.talentflow_api.imports.domain;

import com.talentflow_api.catalogue.domain.Course;
import com.talentflow_api.catalogue.domain.LearningProvider;
import com.talentflow_api.common.domain.AuditableEntity;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.requests.domain.TrainingRequest;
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
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(
        name = "learning_activities",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_learning_activities_natural_key",
                    columnNames = {"provider_id", "activity_origin", "source_natural_key"})
        })
@Getter
@Setter
@NoArgsConstructor
public class LearningActivity extends AuditableEntity {

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "provider_id", nullable = false)
    private LearningProvider provider;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ActivityOrigin activityOrigin;

    @NotBlank @Size(max = 512) @Column(nullable = false, length = 512)
    private String sourceNaturalKey;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_id")
    private Employee employee;

    @Size(max = 320) @Column(length = 320)
    private String unresolvedEmail;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id")
    private Course course;

    @Size(max = 128) @Column(length = 128)
    private String providerContentId;

    @Size(max = 500) @Column(length = 500)
    private String contentName;

    @Size(max = 64) @Column(length = 64)
    private String contentType;

    @Column(precision = 7, scale = 4)
    private BigDecimal progressPercent;

    @Size(max = 32) @Column(length = 32)
    private String rawProgressValue;

    @Column(nullable = false)
    private boolean completed;

    private Instant completionAt;

    private LocalDate activityDate;

    @Column(precision = 14, scale = 4)
    private BigDecimal spentHours;

    @Column(precision = 14, scale = 4)
    private BigDecimal estimatedDurationHours;

    private LocalDate registrationStart;

    private LocalDate registrationEnd;

    private Instant firstCompletionAt;

    @Size(max = 16) @Column(length = 16)
    private String successFlag;

    @Size(max = 64) @Column(length = 64)
    private String groupingCode;

    @Size(max = 500) @Column(length = 500)
    private String sessionName;

    @Size(max = 128) @Column(length = 128)
    private String externalSubjectId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "request_id")
    private TrainingRequest request;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "import_batch_id")
    private ImportBatch importBatch;

    @Size(max = 500) @Column(length = 500)
    private String provenance;
}
