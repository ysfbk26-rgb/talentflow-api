package com.talentflow_api.catalogue.repository;

import com.talentflow_api.catalogue.domain.LearningPathAssignment;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LearningPathAssignmentRepository extends JpaRepository<LearningPathAssignment, UUID> {
    Optional<LearningPathAssignment> findByAssignmentCode(String assignmentCode);

    List<LearningPathAssignment> findByEmployeeId(UUID employeeId);
}
