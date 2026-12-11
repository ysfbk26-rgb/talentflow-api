package com.talentflow_api.ifcam.repository;

import com.talentflow_api.ifcam.domain.DirectorySnapshotKind;
import com.talentflow_api.ifcam.domain.IfcamDirectorySnapshot;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IfcamDirectorySnapshotRepository extends JpaRepository<IfcamDirectorySnapshot, UUID> {
    Optional<IfcamDirectorySnapshot> findByKindAndLabel(DirectorySnapshotKind kind, String label);
}
