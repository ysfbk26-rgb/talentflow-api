package com.talentflow_api.organization.repository;

import com.talentflow_api.organization.domain.Employee;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmployeeRepository extends JpaRepository<Employee, UUID>, JpaSpecificationExecutor<Employee> {
    Optional<Employee> findByPersonReference(String personReference);

    Optional<Employee> findByEmailKlxIgnoreCase(String emailKlx);

    Optional<Employee> findByEmailIgnoreCase(String email);

    Optional<Employee> findByClientEmailIgnoreCase(String clientEmail);

    Optional<Employee> findByInternalKlxCode(String internalKlxCode);

    Optional<Employee> findByExternalKlxCode(String externalKlxCode);

    /** Current HR identity: Email K Lx, Email or Client Email, compared on the normalized (lower-case) value. */
    @Query("""
            select e from Employee e
            where lower(e.emailKlx) = :email or lower(e.email) = :email or lower(e.clientEmail) = :email
            """)
    List<Employee> findAllByCurrentEmail(@Param("email") String normalizedEmail);

    List<Employee> findByManagerId(UUID managerId);

    long countByManagerId(UUID managerId);
}
