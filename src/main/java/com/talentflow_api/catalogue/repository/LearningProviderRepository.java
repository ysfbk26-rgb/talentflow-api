package com.talentflow_api.catalogue.repository;

import com.talentflow_api.catalogue.domain.LearningProvider;
import com.talentflow_api.catalogue.domain.ProviderCode;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LearningProviderRepository extends JpaRepository<LearningProvider, UUID> {
    Optional<LearningProvider> findByCode(ProviderCode code);
}
