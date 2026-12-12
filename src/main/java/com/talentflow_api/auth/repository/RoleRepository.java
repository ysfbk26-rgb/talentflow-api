package com.talentflow_api.auth.repository;

import com.talentflow_api.auth.domain.Role;
import com.talentflow_api.common.security.AppRole;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<Role, UUID> {

    Optional<Role> findByCode(AppRole code);
}
