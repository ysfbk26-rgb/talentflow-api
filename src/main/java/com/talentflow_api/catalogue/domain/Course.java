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
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(
        name = "courses",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_courses_provider_content",
                    columnNames = {"provider_id", "provider_content_id"})
        })
@Getter
@Setter
@NoArgsConstructor
public class Course extends AuditableEntity {

    @NotBlank @Size(max = 32) @Column(nullable = false, unique = true, length = 32)
    private String courseCode;

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "provider_id", nullable = false)
    private LearningProvider provider;

    @NotBlank @Size(max = 128) @Column(nullable = false, length = 128)
    private String providerContentId;

    @NotBlank @Size(max = 500) @Column(nullable = false, length = 500)
    private String title;

    @Column(length = 4000)
    private String description;

    @NotBlank @Size(max = 64) @Column(nullable = false, length = 64)
    private String category;

    @PositiveOrZero @Column(precision = 12, scale = 4)
    private BigDecimal durationHours;

    @NotNull @PositiveOrZero @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal costEur;

    @Column(nullable = false)
    private boolean active;

    @Size(max = 2048) @Column(length = 2048)
    private String externalUrl;

    @Size(max = 500) @Column(length = 500)
    private String urlProvenance;
}
