package com.talentflow_api.common.domain;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Insert-only rows. Timestamps are assigned here so audit recording does not recurse through the JPA auditor.
 */
@MappedSuperclass
@Getter
@Setter
@NoArgsConstructor
public abstract class AppendOnlyEntity extends IdentifiableEntity {

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void assignCreatedAt() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
