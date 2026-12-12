package com.talentflow_api.ifcam.domain;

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
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "ifcam_directory_snapshots")
@Getter
@Setter
@NoArgsConstructor
public class IfcamDirectorySnapshot extends AuditableEntity {

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private DirectorySnapshotKind kind;

    @NotBlank @Size(max = 128) @Column(nullable = false, length = 128)
    private String label;

    private LocalDate referenceDate;

    @Size(max = 512) @Column(length = 512)
    private String sourceFile;

    @NotNull @Column(nullable = false)
    private Instant generatedAt;
}
