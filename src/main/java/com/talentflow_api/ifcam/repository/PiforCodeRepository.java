package com.talentflow_api.ifcam.repository;

import com.talentflow_api.ifcam.domain.PiforCode;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PiforCodeRepository extends JpaRepository<PiforCode, UUID> {
    Optional<PiforCode> findByCode(String code);
}
