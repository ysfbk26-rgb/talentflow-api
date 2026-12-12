package com.talentflow_api.imports.repository;

import com.talentflow_api.imports.domain.PlatformAccess;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlatformAccessRepository extends JpaRepository<PlatformAccess, UUID> {
    Optional<PlatformAccess> findByAccessCode(String accessCode);

    Optional<PlatformAccess> findByEmployeeIdAndProviderId(UUID employeeId, UUID providerId);
}
