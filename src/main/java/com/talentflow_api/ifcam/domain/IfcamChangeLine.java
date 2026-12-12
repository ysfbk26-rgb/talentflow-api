package com.talentflow_api.ifcam.domain;

import com.talentflow_api.common.domain.AppendOnlyEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(
        name = "ifcam_change_lines",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_ifcam_change_lines_field",
                    columnNames = {"sync_run_id", "external_id", "field_name"})
        })
@Getter
@Setter
@NoArgsConstructor
public class IfcamChangeLine extends AppendOnlyEntity {

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sync_run_id", nullable = false)
    private IfcamSyncRun syncRun;

    @NotBlank @Size(max = 250) @Column(nullable = false, length = 250)
    private String externalId;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ChangeAction action;

    @NotBlank @Size(max = 64) @Column(nullable = false, length = 64)
    private String fieldName;

    @Column(length = 4000)
    private String beforeValue;

    @Column(length = 4000)
    private String afterValue;

    @Column(nullable = false)
    private int sortOrder;
}
