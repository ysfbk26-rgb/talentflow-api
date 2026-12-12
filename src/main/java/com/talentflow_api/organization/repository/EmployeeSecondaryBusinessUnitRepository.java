package com.talentflow_api.organization.repository;

import com.talentflow_api.organization.domain.EmployeeSecondaryBusinessUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface EmployeeSecondaryBusinessUnitRepository extends JpaRepository<EmployeeSecondaryBusinessUnit, UUID> {
    List<EmployeeSecondaryBusinessUnit> findByEmployeeIdOrderBySourceOrder(UUID employeeId);

    @Query("select s from EmployeeSecondaryBusinessUnit s join fetch s.businessUnit")
    List<EmployeeSecondaryBusinessUnit> findAllWithBusinessUnit();

    void deleteByEmployeeId(UUID employeeId);
}
