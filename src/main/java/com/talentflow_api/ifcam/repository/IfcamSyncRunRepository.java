package com.talentflow_api.ifcam.repository;

import com.talentflow_api.ifcam.domain.IfcamSyncRun;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IfcamSyncRunRepository extends JpaRepository<IfcamSyncRun, UUID> {}
