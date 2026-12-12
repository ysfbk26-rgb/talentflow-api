package com.talentflow_api.requests.service;

import com.talentflow_api.requests.domain.ApprovalDecision;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** API contracts for training requests, decisions and approver configuration. */
public final class RequestDtos {

    private RequestDtos() {}

    public record EmployeeRef(UUID id, String fullName, String email, UUID businessUnitId, String businessUnitName) {}

    public record DecisionDto(
            UUID id,
            String approvalCode,
            int sequenceNo,
            String role,
            String decision,
            LocalDate decisionDate,
            Instant decidedAt,
            String approverEmail,
            String approverName,
            String comment,
            boolean seeded) {}

    public record RequestDto(
            UUID id,
            String requestCode,
            EmployeeRef employee,
            String subjectType,
            UUID courseId,
            String courseCode,
            String title,
            UUID certificationId,
            LocalDate requestDate,
            BigDecimal costEur,
            String currency,
            BigDecimal durationHours,
            String costCentre,
            String justification,
            boolean paid,
            String state,
            String currentStage,
            List<String> requiredStages,
            int approvedStages,
            boolean canDecide,
            String provenance,
            Instant createdAt,
            List<DecisionDto> decisions) {}

    public record RequestFilter(
            String state,
            Boolean pendingMyApproval,
            Boolean paid,
            UUID businessUnitId,
            String search,
            UUID employeeId) {

        public RequestFilter(
                String state, Boolean pendingMyApproval, Boolean paid, UUID businessUnitId, String search) {
            this(state, pendingMyApproval, paid, businessUnitId, search, null);
        }
    }

    public record SubmitRequest(
            UUID employeeId,
            UUID courseId,
            @Size(max = 250) String title,
            @PositiveOrZero BigDecimal costEur,
            @PositiveOrZero BigDecimal durationHours,
            @Size(max = 64) String costCentre,
            @NotBlank @Size(max = 4000) String justification) {}

    public record DecisionRequest(
            @NotNull ApprovalDecision decision,
            @Size(max = 1000) String comment) {}

    public record ApproverDto(UUID userId, String email, UUID employeeId, String fullName, boolean active) {}

    public record ApproverRoleDto(
            String role, int sequenceNo, boolean paidOnly, String defaultRule, List<ApproverDto> approvers) {}

    public record ApproverUpdate(
            UUID employeeId, UUID userId, @Size(max = 320) String email) {}
}
