package com.talentflow_api.ifcam.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Step 3C IFCAM sync response contracts. */
public final class IfcamDtos {

    private IfcamDtos() {}

    public record SyncRunDto(
            UUID id,
            LocalDate referenceDate,
            String status,
            UUID baselineSnapshotId,
            String baselineLabel,
            UUID outputSnapshotId,
            String actorEmail,
            Instant startedAt,
            Instant finishedAt,
            int totalRows,
            int addedCount,
            int removedCount,
            int modifiedCount,
            int modifiedRecords,
            int unchangedCount,
            int exceptionCount,
            String message) {}

    public record ExceptionDto(UUID id, String externalId, UUID employeeId, String code, String message) {}

    public record SyncRunDetailDto(
            SyncRunDto run,
            Map<String, Long> changesByField,
            Map<String, Long> exceptionsByCode,
            List<ExceptionDto> exceptions,
            List<String> headers) {}

    public record ChangeLineDto(
            UUID id, String externalId, String action, String field, String before, String after, int sortOrder) {}
}
