package com.talentflow_api.ifcam.repository;

import com.talentflow_api.ifcam.domain.PiforTargetGroup;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PiforTargetGroupRepository extends JpaRepository<PiforTargetGroup, UUID> {
    Optional<PiforTargetGroup> findByName(String name);
}
