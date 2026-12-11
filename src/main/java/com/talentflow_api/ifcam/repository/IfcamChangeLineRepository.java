package com.talentflow_api.ifcam.repository;

import com.talentflow_api.ifcam.domain.IfcamChangeLine;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IfcamChangeLineRepository extends JpaRepository<IfcamChangeLine, UUID> {
    List<IfcamChangeLine> findBySyncRunIdOrderBySortOrder(UUID syncRunId);
}
