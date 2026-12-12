package com.talentflow_api.skills.domain;

import com.talentflow_api.common.domain.AppendOnlyEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One catalog skill. normalizedName (trimmed, lower-case) keeps "Java" and "JAVA" as the same skill. */
@Entity
@Table(name = "skills")
@Getter
@Setter
@NoArgsConstructor
public class Skill extends AppendOnlyEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private SkillCategory category;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, unique = true, length = 100)
    private String normalizedName;

    @Column(name = "is_custom", nullable = false)
    private boolean custom;

    @Column(name = "created_by_user_id")
    private UUID createdByUserId;
}
