package com.talentflow_api.ifcam.repository;

import com.talentflow_api.ifcam.domain.IfcamDirectoryEntry;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IfcamDirectoryEntryRepository extends JpaRepository<IfcamDirectoryEntry, UUID> {
    Optional<IfcamDirectoryEntry> findBySnapshotIdAndExternalId(UUID snapshotId, String externalId);

    List<IfcamDirectoryEntry> findBySnapshotIdOrderByInsertionOrder(UUID snapshotId);
}
