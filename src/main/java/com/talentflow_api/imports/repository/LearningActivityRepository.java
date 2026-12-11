package com.talentflow_api.imports.repository;

import com.talentflow_api.imports.domain.ActivityOrigin;
import com.talentflow_api.imports.domain.LearningActivity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LearningActivityRepository extends JpaRepository<LearningActivity, UUID> {
    Optional<LearningActivity> findByProviderIdAndActivityOriginAndSourceNaturalKey(
            UUID providerId, ActivityOrigin activityOrigin, String sourceNaturalKey);
}
