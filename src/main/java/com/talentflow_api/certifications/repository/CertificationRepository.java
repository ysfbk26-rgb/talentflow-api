package com.talentflow_api.certifications.repository;

import com.talentflow_api.certifications.domain.Certification;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CertificationRepository extends JpaRepository<Certification, UUID> {
    Optional<Certification> findByCertificationCode(String certificationCode);

    @Query("select c from Certification c left join fetch c.employee")
    List<Certification> findAllWithEmployee();
}
