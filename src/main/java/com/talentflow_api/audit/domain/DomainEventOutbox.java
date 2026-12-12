package com.talentflow_api.audit.domain;

import com.talentflow_api.common.domain.AppendOnlyEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
@Table(name = "domain_event_outbox")
@Getter
@Setter
@NoArgsConstructor
public class DomainEventOutbox extends AppendOnlyEntity {

    @NotBlank @Size(max = 128) @Column(nullable = false, length = 128)
    private String eventType;

    @NotNull @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String payload;

    @NotNull @Column(nullable = false)
    private Instant occurredAt;

    private Instant publishedAt;
}
