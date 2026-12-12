package com.talentflow_api.auth.repository;

import com.talentflow_api.auth.domain.AppUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

    @EntityGraph(attributePaths = {"roleAssignments", "roleAssignments.role"})
    Optional<AppUser> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    @EntityGraph(attributePaths = {"roleAssignments", "roleAssignments.role", "employee"})
    Optional<AppUser> findWithRolesAndEmployeeById(UUID id);

    List<AppUser> findByEmployeeIsNull();

    boolean existsByEmployeeId(UUID employeeId);
}
