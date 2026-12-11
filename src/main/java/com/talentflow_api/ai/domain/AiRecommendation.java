package com.talentflow_api.ai.domain;

import com.talentflow_api.common.domain.AuditableEntity;
import com.talentflow_api.common.security.AppRole;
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
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "ai_recommendations")
@Getter
@Setter
@NoArgsConstructor
public class AiRecommendation extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "interaction_id")
    private AiInteraction interaction;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private AppRole audienceRole;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private AiScopeType scopeType;

    @Size(max = 128) @Column(length = 128)
    private String scopeKey;

    @NotBlank @Column(nullable = false, length = 4000)
    private String recommendationText;

    @NotNull @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String evidenceRefs;
}
