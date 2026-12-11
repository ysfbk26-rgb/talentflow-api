package com.talentflow_api.organization.domain;

import com.talentflow_api.common.domain.AuditableEntity;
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
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Earlier contractual state for a person. These rows never increase current headcount.
 */
@Entity
@Table(
        name = "employee_contract_histories",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_contract_history_person_row",
                    columnNames = {"person_reference", "source_row"})
        })
@Getter
@Setter
@NoArgsConstructor
public class EmployeeContractHistory extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_id")
    private Employee employee;

    @NotBlank @Size(max = 320) @Column(nullable = false, length = 320)
    private String personReference;

    @NotNull @Column(nullable = false)
    private Integer sourceRow;

    @Size(max = 250) @Column(length = 250)
    private String fullName;

    @Size(max = 250) @Column(length = 250)
    private String shortName;

    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private EmployeeType employeeType;

    @Size(max = 32) @Column(length = 32)
    private String internalKlxCode;

    @Size(max = 32) @Column(length = 32)
    private String externalKlxCode;

    @Size(max = 128) @Column(length = 128)
    private String organization;

    @Size(max = 128) @Column(length = 128)
    private String businessUnitName;

    @Size(max = 500) @Column(length = 500)
    private String otherBu;

    @Size(max = 250) @Column(length = 250)
    private String teamName;

    @Size(max = 500) @Column(length = 500)
    private String otherTeam;

    @Size(max = 320) @Column(length = 320)
    private String email;

    @Size(max = 320) @Column(length = 320)
    private String emailKlx;

    @Size(max = 320) @Column(length = 320)
    private String clientEmail;

    @Size(max = 250) @Column(length = 250)
    private String profile;

    @Size(max = 32) @Column(length = 32)
    private String seniority;

    private LocalDate entryDate;

    private LocalDate internalizationDate;

    private LocalDate leaveDate;

    @Size(max = 128) @Column(length = 128)
    private String windowsAccount;

    @Size(max = 128) @Column(length = 128)
    private String hrRole;

    @Size(max = 250) @Column(length = 250)
    private String managerName;

    @Size(max = 320) @Column(length = 320)
    private String managerEmail;

    @Size(max = 8) @Column(length = 8)
    private String frenchSpeaker;

    @Size(max = 8) @Column(length = 8)
    private String englishSpeaker;

    @Size(max = 8) @Column(length = 8)
    private String portugueseSpeaker;

    private LocalDate dateOfBirth;

    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private Gender gender;

    @Size(max = 64) @Column(length = 64)
    private String nationality;

    @Column(length = 4000)
    private String hardSkills;

    @Column(length = 4000)
    private String softSkills;

    @Size(max = 250) @Column(length = 250)
    private String jobTitle;

    @Column(length = 4000)
    private String commentary;

    private Boolean active;

    private Boolean invited;
}
