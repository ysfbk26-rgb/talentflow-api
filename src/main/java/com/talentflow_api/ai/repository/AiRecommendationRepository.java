package com.talentflow_api.ai.repository;

import com.talentflow_api.ai.domain.AiRecommendation;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiRecommendationRepository extends JpaRepository<AiRecommendation, UUID> {
    List<AiRecommendation> findByInteractionId(UUID interactionId);
}
