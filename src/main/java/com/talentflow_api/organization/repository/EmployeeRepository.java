package com.talentflow_api.organization.repository;

import com.talentflow_api.organization.domain.Employee;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeRepository extends JpaRepository<Employee, UUID> {
    Optional<Employee> findByPersonReference(String personReference);

    Optional<Employee> findByEmailKlxIgnoreCase(String emailKlx);

    Optional<Employee> findByEmailIgnoreCase(String email);

    Optional<Employee> findByClientEmailIgnoreCase(String clientEmail);

    Optional<Employee> findByInternalKlxCode(String internalKlxCode);

    Optional<Employee> findByExternalKlxCode(String externalKlxCode);
}
