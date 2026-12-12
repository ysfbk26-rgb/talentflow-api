package com.talentflow_api.catalogue.domain;

import com.talentflow_api.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(
        name = "learning_path_modules",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_path_modules_code",
                    columnNames = {"learning_path_id", "module_code"}),
            @UniqueConstraint(
                    name = "uk_path_modules_sequence",
                    columnNames = {"learning_path_id", "sequence_no"})
        })
@Getter
@Setter
@NoArgsConstructor
public class LearningPathModule extends AuditableEntity {

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "learning_path_id", nullable = false)
    private LearningPath learningPath;

    @NotBlank @Size(max = 32) @Column(nullable = false, length = 32)
    private String moduleCode;

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @Column(nullable = false)
    private boolean mandatory;

    @NotNull @Positive @Column(nullable = false)
    private Integer sequenceNo;
}
