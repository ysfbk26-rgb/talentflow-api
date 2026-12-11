package com.talentflow_api.ifcam.domain;

import com.talentflow_api.common.domain.AppendOnlyEntity;
import com.talentflow_api.organization.domain.Employee;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

@Entity
@Table(name = "ifcam_processing_exceptions")
@Getter
@Setter
@NoArgsConstructor
public class IfcamProcessingException extends AppendOnlyEntity {

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sync_run_id", nullable = false)
    private IfcamSyncRun syncRun;

    @Size(max = 250) @Column(length = 250)
    private String externalId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_id")
    private Employee employee;

    @NotBlank @Size(max = 64) @Column(nullable = false, length = 64)
    private String exceptionCode;

    @NotBlank @Column(nullable = false, length = 4000)
    private String message;
}
