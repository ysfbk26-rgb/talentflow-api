package com.talentflow_api.ifcam.repository;

import com.talentflow_api.ifcam.domain.PiforTargetGroupCode;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PiforTargetGroupCodeRepository extends JpaRepository<PiforTargetGroupCode, UUID> {
    List<PiforTargetGroupCode> findByTargetGroupIdOrderBySortOrder(UUID targetGroupId);
}
