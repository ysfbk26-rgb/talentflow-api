package com.talentflow_api.imports.domain;

import com.talentflow_api.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "import_batches")
@Getter
@Setter
@NoArgsConstructor
public class ImportBatch extends AuditableEntity {

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ImportSourceType sourceType;

    @NotBlank @Size(max = 512) @Column(nullable = false, length = 512)
    private String fileName;

    @NotBlank @Size(max = 64) @Column(nullable = false, length = 64)
    private String contentSha256;

    @Size(max = 128) @Column(length = 128)
    private String periodLabel;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ImportBatchStatus status;

    @Column(nullable = false)
    private int rowCount;

    @Column(nullable = false)
    private int importedCount;

    @Column(nullable = false)
    private int diagnosticCount;

    @Size(max = 320) @Column(length = 320)
    private String importedBy;

    @NotNull @Column(nullable = false)
    private Instant startedAt;

    private Instant finishedAt;
}
