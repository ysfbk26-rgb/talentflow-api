package com.talentflow_api.catalogue.repository;

import com.talentflow_api.catalogue.domain.LearningPath;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LearningPathRepository extends JpaRepository<LearningPath, UUID> {
    Optional<LearningPath> findByPathCode(String pathCode);
}
