package com.talentflow_api.compliance.repository;

import com.talentflow_api.compliance.domain.EmployeeComplianceStatus;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeComplianceStatusRepository extends JpaRepository<EmployeeComplianceStatus, UUID> {
    Optional<EmployeeComplianceStatus> findByEmployeeId(UUID employeeId);
}
