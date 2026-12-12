package com.talentflow_api.requests.repository;

import com.talentflow_api.requests.domain.TrainingApproval;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TrainingApprovalRepository extends JpaRepository<TrainingApproval, UUID> {
    Optional<TrainingApproval> findByApprovalCode(String approvalCode);

    List<TrainingApproval> findByRequestIdOrderBySequenceNo(UUID requestId);

    boolean existsByRequestIdAndApproverIsNotNull(UUID requestId);
}
