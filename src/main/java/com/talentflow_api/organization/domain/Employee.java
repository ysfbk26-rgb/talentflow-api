package com.talentflow_api.organization.domain;

import com.talentflow_api.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "employees")
@Getter
@Setter
@NoArgsConstructor
public class Employee extends AuditableEntity {

    @NotBlank @Size(max = 320) @Column(nullable = false, unique = true, length = 320)
    private String personReference;

    @NotBlank @Size(max = 250) @Column(nullable = false, length = 250)
    private String fullName;

    @Size(max = 250) @Column(length = 250)
    private String shortName;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private EmployeeType employeeType;

    @Size(max = 32) @Column(length = 32)
    private String internalKlxCode;

    @Size(max = 32) @Column(length = 32)
    private String externalKlxCode;

    @Size(max = 128) @Column(length = 128)
    private String organization;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "primary_business_unit_id")
    private BusinessUnit primaryBusinessUnit;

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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manager_id")
    private Employee manager;

    @OneToMany(mappedBy = "manager", fetch = FetchType.LAZY)
    private Set<Employee> directReports = new HashSet<>();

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

    @Column(nullable = false)
    private boolean active;

    @Column(nullable = false)
    private boolean invited;

    @Size(max = 500) @Column(length = 500)
    private String provenance;

    /** Immutable IFCAM identity; assigned once from the previous directory, a movement or a generated NEW- id. */
    @Size(max = 250) @Column(length = 250)
    private String ifcamExternalId;

    /** Last time the employee confirmed their MySkills board; null until first reviewed. */
    private Instant skillsReviewedAt;
}
