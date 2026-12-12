package com.talentflow_api.ifcam.domain;

import com.talentflow_api.catalogue.domain.Course;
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
        name = "pifor_course_mappings",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_pifor_course_mappings_code_course",
                    columnNames = {"pifor_code_id", "course_code"})
        })
@Getter
@Setter
@NoArgsConstructor
public class PiforCourseMapping extends AuditableEntity {

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pifor_code_id", nullable = false)
    private PiforCode piforCode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id")
    private Course course;

    @NotBlank @Size(max = 32) @Column(nullable = false, length = 32)
    private String courseCode;

    @NotBlank @Size(max = 128) @Column(nullable = false, length = 128)
    private String providerContentId;

    @NotNull @Positive @Column(nullable = false)
    private Integer initialDeadlineDays;

    @Size(max = 500) @Column(length = 500)
    private String provenance;
}
