package com.talentflow_api.organization.repository;

import com.talentflow_api.organization.domain.EmployeeEmailAlias;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface EmployeeEmailAliasRepository extends JpaRepository<EmployeeEmailAlias, UUID> {
    List<EmployeeEmailAlias> findByEmailIgnoreCase(String email);

    @Query("select a from EmployeeEmailAlias a join fetch a.employee")
    List<EmployeeEmailAlias> findAllWithEmployee();

    Optional<EmployeeEmailAlias> findFirstByEmailIgnoreCase(String email);
}
