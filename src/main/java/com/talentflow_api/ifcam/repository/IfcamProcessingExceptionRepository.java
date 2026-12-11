package com.talentflow_api.ifcam.repository;

import com.talentflow_api.ifcam.domain.IfcamProcessingException;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IfcamProcessingExceptionRepository extends JpaRepository<IfcamProcessingException, UUID> {
    List<IfcamProcessingException> findBySyncRunId(UUID syncRunId);
}
