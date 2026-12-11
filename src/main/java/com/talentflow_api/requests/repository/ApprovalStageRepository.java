package com.talentflow_api.requests.repository;

import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.requests.domain.ApprovalStage;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApprovalStageRepository extends JpaRepository<ApprovalStage, UUID> {
    Optional<ApprovalStage> findBySequenceNo(Integer sequenceNo);

    Optional<ApprovalStage> findByRoleCode(AppRole roleCode);

    List<ApprovalStage> findAllByOrderBySequenceNoAsc();
}
