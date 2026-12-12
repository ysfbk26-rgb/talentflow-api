package com.talentflow_api.organization.repository;

import com.talentflow_api.organization.domain.BuAlias;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BuAliasRepository extends JpaRepository<BuAlias, UUID> {
    Optional<BuAlias> findBySourceNameIgnoreCase(String sourceName);
}
