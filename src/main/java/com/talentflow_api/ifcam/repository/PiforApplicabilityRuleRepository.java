package com.talentflow_api.ifcam.repository;

import com.talentflow_api.ifcam.domain.PiforApplicabilityRule;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PiforApplicabilityRuleRepository extends JpaRepository<PiforApplicabilityRule, UUID> {
    List<PiforApplicabilityRule> findAllByOrderByPriorityAsc();
}
