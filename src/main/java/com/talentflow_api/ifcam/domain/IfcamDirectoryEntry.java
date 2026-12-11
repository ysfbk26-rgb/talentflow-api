package com.talentflow_api.ifcam.domain;

import com.talentflow_api.common.domain.AuditableEntity;
import com.talentflow_api.organization.domain.Employee;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One row of the 28-column IFCAM directory contract. Header suffixes (#, !) are not part of the column names;
 * the export writer restores the literal contract headers.
 */
@Entity
@Table(
        name = "ifcam_directory_entries",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_ifcam_entries_snapshot_external",
                    columnNames = {"snapshot_id", "external_id"}),
            @UniqueConstraint(
                    name = "uk_ifcam_entries_snapshot_order",
                    columnNames = {"snapshot_id", "insertion_order"})
        })
@Getter
@Setter
@NoArgsConstructor
public class IfcamDirectoryEntry extends AuditableEntity {

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "snapshot_id", nullable = false)
    private IfcamDirectorySnapshot snapshot;

    @Column(nullable = false)
    private int insertionOrder;

    @NotBlank @Size(max = 250) @Column(nullable = false, length = 250)
    private String externalId;

    @NotBlank @Size(max = 250) @Column(nullable = false, length = 250)
    private String login;

    @NotBlank @Size(max = 250) @Column(nullable = false, length = 250)
    private String lastName;

    @NotBlank @Size(max = 250) @Column(nullable = false, length = 250)
    private String firstName;

    @NotBlank @Size(max = 250) @Column(nullable = false, length = 250)
    private String mail;

    @Size(max = 250) @Column(length = 250)
    private String importDomainExternalId;

    @Size(max = 250) @Column(length = 250)
    private String structureExternalId;

    @Size(max = 50) @Column(length = 50)
    private String importCodeProfils;

    @Size(max = 8) @Column(length = 8)
    private String prefix;

    @Size(max = 250) @Column(length = 250)
    private String positionTitle;

    private LocalDate jobStartedOn;

    @Column(length = 16)
    private IfcamCategory category;

    @Size(max = 250) @Column(length = 250)
    private String managerExternalId;

    @Size(max = 250) @Column(length = 250)
    private String code;

    @Size(max = 250) @Column(length = 250)
    private String passwordClear;

    @Size(max = 8) @Column(length = 8)
    private String gender;

    private LocalDate bornOn;

    private LocalDate domainStartedOn;

    private LocalDate startedOn;

    private LocalDate finishedOn;

    @Size(max = 8) @Column(length = 8)
    private String languageCode;

    @Size(max = 3500) @Column(name = "optional_field_1", length = 3500)
    private String optionalField1;

    @Size(max = 3500) @Column(name = "optional_field_2", length = 3500)
    private String optionalField2;

    @Size(max = 3500) @Column(name = "optional_field_3", length = 3500)
    private String optionalField3;

    @Size(max = 3500) @Column(name = "optional_field_4", length = 3500)
    private String optionalField4;

    @Size(max = 16) @Column(name = "optional_enum_field_4", length = 16)
    private String optionalEnumField4;

    @Size(max = 3500) @Column(name = "optional_field_5", length = 3500)
    private String optionalField5;

    @Size(max = 250) @Column(length = 250)
    private String importName;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_id")
    private Employee employee;
}
