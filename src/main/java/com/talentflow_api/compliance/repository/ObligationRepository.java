package com.talentflow_api.compliance.repository;

import com.talentflow_api.compliance.domain.Obligation;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ObligationRepository extends JpaRepository<Obligation, UUID> {
    List<Obligation> findByEmployeeId(UUID employeeId);

    Optional<Obligation> findByEmployeeIdAndCourseId(UUID employeeId, UUID courseId);

    Optional<Obligation> findByEmployeeIdAndCertificationId(UUID employeeId, UUID certificationId);
}
