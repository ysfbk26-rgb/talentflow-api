package com.talentflow_api.organization.repository;

import com.talentflow_api.organization.domain.BusinessUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BusinessUnitRepository extends JpaRepository<BusinessUnit, UUID> {
    Optional<BusinessUnit> findByCanonicalName(String canonicalName);

    Optional<BusinessUnit> findByIfcamStructureExternalId(String ifcamStructureExternalId);

    Optional<BusinessUnit> findByCanonicalNameIgnoreCase(String canonicalName);

    List<BusinessUnit> findAllByOrderByCanonicalNameAsc();
}
