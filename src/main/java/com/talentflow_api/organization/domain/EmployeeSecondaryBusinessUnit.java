package com.talentflow_api.organization.domain;

import com.talentflow_api.common.domain.IdentifiableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(
        name = "employee_secondary_business_units",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_employee_secondary_bu",
                    columnNames = {"employee_id", "business_unit_id"})
        })
@Getter
@Setter
@NoArgsConstructor
public class EmployeeSecondaryBusinessUnit extends IdentifiableEntity {

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private Employee employee;

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "business_unit_id", nullable = false)
    private BusinessUnit businessUnit;

    @Column(nullable = false)
    private int sourceOrder;
}
