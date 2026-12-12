package com.talentflow_api.certifications.repository;

import com.talentflow_api.certifications.domain.Certification;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CertificationRepository extends JpaRepository<Certification, UUID> {
    Optional<Certification> findByCertificationCode(String certificationCode);
}
