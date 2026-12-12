package com.talentflow_api.catalogue.repository;

import com.talentflow_api.catalogue.domain.LearningPathModule;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LearningPathModuleRepository extends JpaRepository<LearningPathModule, UUID> {
    List<LearningPathModule> findByLearningPathIdOrderBySequenceNo(UUID learningPathId);
}
