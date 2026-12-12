package com.talentflow_api.organization.repository;

import com.talentflow_api.organization.domain.EmployeeEmailAlias;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeEmailAliasRepository extends JpaRepository<EmployeeEmailAlias, UUID> {
    List<EmployeeEmailAlias> findByEmailIgnoreCase(String email);

    Optional<EmployeeEmailAlias> findFirstByEmailIgnoreCase(String email);
}
