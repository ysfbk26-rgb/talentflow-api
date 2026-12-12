package com.talentflow_api.assignments.service;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Assignment request and response contracts (AT01 / AT06). */
public final class AssignmentDtos {

    private AssignmentDtos() {}

    public record EmployeeRef(UUID id, String fullName, String email, String businessUnitName) {}

    public record CourseRef(
            UUID id,
            String courseCode,
            String title,
            String provider,
            BigDecimal costEur,
            boolean paid,
            boolean active) {}

    /**
     * @param assignmentType MANDATORY, RECOMMENDATION or VOLUNTARY
     * @param status derived display status: ASSIGNED (mandatory), PENDING / ACCEPTED / DECLINED (recommendation),
     *     ENROLLED (voluntary)
     * @param countsForCompliance true only for MANDATORY assignments (the compliance denominator)
     */
    public record AssignmentDto(
            UUID id,
            String assignmentCode,
            EmployeeRef employee,
            CourseRef course,
            String assignmentType,
            String status,
            String recommendationResponse,
            LocalDate assignedDate,
            LocalDate targetDate,
            String assignedByEmail,
            String provenance,
            boolean countsForCompliance,
            Instant createdAt) {}

    public record AssignmentFilter(
            UUID employeeId, UUID courseId, String assignmentType, String status, String search) {}

    public record BulkAssignRequest(
            @NotNull UUID courseId,
            @NotEmpty @Size(max = 5000) List<@NotNull UUID> employeeIds,
            @NotNull @JsonAlias("targetDate") LocalDate dueDate,
            @Size(max = 200) String notes) {}

    public record CreateAssignmentRequest(
            @NotNull UUID employeeId,
            @NotNull UUID courseId,
            @NotBlank String assignmentType,
            @JsonAlias("targetDate") LocalDate dueDate,
            @Size(max = 200) String notes) {}

    public record BulkAssignResult(
            UUID courseId,
            String courseCode,
            int requested,
            int created,
            int skippedDuplicates,
            int skippedNotFound,
            LocalDate dueDate,
            List<UUID> createdAssignmentIds) {}

    public record AcceptAllResult(int accepted) {}
}
