package com.talentflow_api.requests.repository;

import com.talentflow_api.requests.domain.TrainingRequest;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TrainingRequestRepository extends JpaRepository<TrainingRequest, UUID> {
    Optional<TrainingRequest> findByRequestCode(String requestCode);
}
