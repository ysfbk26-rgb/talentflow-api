package com.talentflow_api.organization.repository;

import com.talentflow_api.organization.domain.EmployeeSecondaryBusinessUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeSecondaryBusinessUnitRepository extends JpaRepository<EmployeeSecondaryBusinessUnit, UUID> {
    List<EmployeeSecondaryBusinessUnit> findByEmployeeIdOrderBySourceOrder(UUID employeeId);

    void deleteByEmployeeId(UUID employeeId);
}
