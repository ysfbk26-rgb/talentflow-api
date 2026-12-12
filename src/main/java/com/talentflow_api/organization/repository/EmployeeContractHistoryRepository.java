package com.talentflow_api.organization.repository;

import com.talentflow_api.organization.domain.EmployeeContractHistory;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeContractHistoryRepository extends JpaRepository<EmployeeContractHistory, UUID> {
    List<EmployeeContractHistory> findByPersonReferenceOrderBySourceRow(String personReference);

    Optional<EmployeeContractHistory> findByPersonReferenceAndSourceRow(String personReference, Integer sourceRow);

    List<EmployeeContractHistory> findByEmployeeIdOrderBySourceRow(UUID employeeId);
}
