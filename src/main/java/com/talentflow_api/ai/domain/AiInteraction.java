package com.talentflow_api.ai.domain;

import com.talentflow_api.auth.domain.AppUser;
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
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "ai_interactions")
@Getter
@Setter
@NoArgsConstructor
public class AiInteraction extends AuditableEntity {

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private AppRole roleCode;

    @NotBlank @Column(nullable = false, length = 4000)
    private String question;

    @Column(length = 4000)
    private String answer;

    private LocalDate referenceDate;

    @Size(max = 500) @Column(length = 500)
    private String scopeDescriptor;

    @Column(nullable = false)
    private boolean missingDataNoted;

    @Column(nullable = false)
    private boolean refused;

    @Size(max = 500) @Column(length = 500)
    private String refusalReason;

    @Size(max = 64) @Column(length = 64)
    private String intent;

    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    private String citations;
}
