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
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "employee_movements")
@Getter
@Setter
@NoArgsConstructor
public class EmployeeMovement extends AuditableEntity {

    @NotBlank @Size(max = 32) @Column(nullable = false, unique = true, length = 32)
    private String movementCode;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private MovementScenario scenario;

    @NotNull @Column(nullable = false)
    private LocalDate effectiveDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_id")
    private Employee employee;

    @Size(max = 320) @Column(length = 320)
    private String employeeEmailBefore;

    @Size(max = 64) @Column(length = 64)
    private String employeeExternalIdBefore;

    @NotNull @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String beforeState;

    @NotNull @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String afterState;

    @Size(max = 250) @Column(length = 250)
    private String provenance;

    private Instant processedAt;

    @Size(max = 2000) @Column(length = 2000)
    private String processMessage;
}
