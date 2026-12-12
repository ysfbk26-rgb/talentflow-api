package com.talentflow_api.requests.repository;

import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.requests.domain.ApproverIdentity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApproverIdentityRepository extends JpaRepository<ApproverIdentity, UUID> {
    List<ApproverIdentity> findByRoleCodeAndActiveTrue(AppRole roleCode);
}
