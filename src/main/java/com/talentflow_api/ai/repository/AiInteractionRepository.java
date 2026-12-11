package com.talentflow_api.ai.repository;

import com.talentflow_api.ai.domain.AiInteraction;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiInteractionRepository extends JpaRepository<AiInteraction, UUID> {}
