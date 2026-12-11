package com.talentflow_api.config.repository;

import com.talentflow_api.config.domain.BusinessParameter;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BusinessParameterRepository extends JpaRepository<BusinessParameter, UUID> {
    Optional<BusinessParameter> findByParamKey(String paramKey);
}
