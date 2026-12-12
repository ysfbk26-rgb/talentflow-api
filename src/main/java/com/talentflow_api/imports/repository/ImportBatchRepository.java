package com.talentflow_api.imports.repository;

import com.talentflow_api.imports.domain.ImportBatch;
import com.talentflow_api.imports.domain.ImportSourceType;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ImportBatchRepository extends JpaRepository<ImportBatch, UUID>, JpaSpecificationExecutor<ImportBatch> {
    List<ImportBatch> findBySourceTypeAndContentSha256(ImportSourceType sourceType, String contentSha256);
}
