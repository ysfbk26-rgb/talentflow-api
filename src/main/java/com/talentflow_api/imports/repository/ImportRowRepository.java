package com.talentflow_api.imports.repository;

import com.talentflow_api.imports.domain.ImportDisposition;
import com.talentflow_api.imports.domain.ImportRow;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ImportRowRepository extends JpaRepository<ImportRow, UUID>, JpaSpecificationExecutor<ImportRow> {
    Optional<ImportRow> findByBatchIdAndSourceRowNumber(UUID batchId, int sourceRowNumber);

    @Query(
            "select r.disposition as disposition, count(r) as total from ImportRow r where r.batch.id = :batchId group by r.disposition")
    List<DispositionCount> countByDisposition(@Param("batchId") UUID batchId);

    @Query("""
            select r.diagnosticCode as code, count(r) as total from ImportRow r
            where r.batch.id = :batchId and r.diagnosticCode is not null group by r.diagnosticCode
            """)
    List<CodeCount> countByDiagnosticCode(@Param("batchId") UUID batchId);

    interface DispositionCount {
        ImportDisposition getDisposition();

        long getTotal();
    }

    interface CodeCount {
        String getCode();

        long getTotal();
    }
}
