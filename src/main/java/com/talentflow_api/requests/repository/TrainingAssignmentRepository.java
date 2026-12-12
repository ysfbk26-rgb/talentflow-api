package com.talentflow_api.requests.repository;

import com.talentflow_api.requests.domain.TrainingAssignment;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TrainingAssignmentRepository extends JpaRepository<TrainingAssignment, UUID> {
    Optional<TrainingAssignment> findByAssignmentCode(String assignmentCode);
}
