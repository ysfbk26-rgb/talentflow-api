package com.talentflow_api.audit.domain;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.common.domain.AppendOnlyEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "audit_events")
@Getter
@Setter
@NoArgsConstructor
public class AuditEvent extends AppendOnlyEntity {

    @NotNull @Column(nullable = false)
    private Instant occurredAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_user_id")
    private AppUser actor;

    @Size(max = 40) @Column(length = 40)
    private String actorRole;

    @NotBlank @Size(max = 64) @Column(nullable = false, length = 64)
    private String eventType;

    @NotBlank @Size(max = 64) @Column(nullable = false, length = 64)
    private String entityType;

    @Size(max = 64) @Column(length = 64)
    private String entityId;

    @JdbcTypeCode(SqlTypes.JSON)
    private String beforeState;

    @JdbcTypeCode(SqlTypes.JSON)
    private String afterState;

    @Size(max = 512) @Column(length = 512)
    private String sourceFile;

    private Integer sourceRow;

    @Column(length = 4000)
    private String message;

    @Size(max = 64) @Column(length = 64)
    private String correlationId;
}
