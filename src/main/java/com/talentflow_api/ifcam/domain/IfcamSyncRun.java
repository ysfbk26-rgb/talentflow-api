package com.talentflow_api.ifcam.domain;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "ifcam_sync_runs")
@Getter
@Setter
@NoArgsConstructor
public class IfcamSyncRun extends AuditableEntity {

    @NotNull @Column(nullable = false)
    private LocalDate referenceDate;

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "baseline_snapshot_id", nullable = false)
    private IfcamDirectorySnapshot baselineSnapshot;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "output_snapshot_id")
    private IfcamDirectorySnapshot outputSnapshot;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private IfcamSyncStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_user_id")
    private AppUser actor;

    @NotNull @Column(nullable = false)
    private Instant startedAt;

    private Instant finishedAt;

    @Column(nullable = false)
    private int totalRows;

    @Column(nullable = false)
    private int addedCount;

    @Column(nullable = false)
    private int removedCount;

    @Column(nullable = false)
    private int modifiedCount;

    @Column(nullable = false)
    private int modifiedRecords;

    @Column(nullable = false)
    private int unchangedCount;

    @Column(nullable = false)
    private int exceptionCount;

    @Column(length = 2000)
    private String message;
}
