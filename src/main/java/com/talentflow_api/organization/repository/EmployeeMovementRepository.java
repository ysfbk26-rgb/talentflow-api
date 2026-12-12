package com.talentflow_api.organization.repository;

import com.talentflow_api.organization.domain.EmployeeMovement;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeMovementRepository extends JpaRepository<EmployeeMovement, UUID> {
    Optional<EmployeeMovement> findByMovementCode(String movementCode);
}
