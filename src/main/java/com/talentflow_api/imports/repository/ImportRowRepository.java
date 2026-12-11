package com.talentflow_api.imports.repository;

import com.talentflow_api.imports.domain.ImportRow;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImportRowRepository extends JpaRepository<ImportRow, UUID> {
    Optional<ImportRow> findByBatchIdAndSourceRowNumber(UUID batchId, int sourceRowNumber);
}
