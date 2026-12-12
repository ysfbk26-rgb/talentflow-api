package com.talentflow_api.certifications.service;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class CertificationDtos {

    private CertificationDtos() {}

    public record EmployeeRef(UUID id, String fullName, String email, UUID businessUnitId, String businessUnitName) {}

    public record CertificationRef(UUID id, String certificationCode, String name, String validationState) {}

    public record CertificationDto(
            UUID id,
            String certificationCode,
            EmployeeRef employee,
            String name,
            String issuer,
            LocalDate obtainedDate,
            LocalDate expiryDate,
            boolean roleRelevant,
            String validationState,
            Instant validatedAt,
            String validatedByEmail,
            String rejectionReason,
            String evidenceReference,
            BigDecimal costEur,
            String currency,
            CertificationRef replaces,
            List<CertificationRef> renewals,
            String expiryStatus,
            boolean countsForCompliance,
            UUID linkedRequestId,
            String linkedRequestState,
            String provenance,
            Instant createdAt) {}

    public record CertificationFilter(String validationState, Boolean roleRelevant, UUID employeeId, String search) {}

    public record SubmitCertification(
            UUID employeeId,
            @NotBlank @Size(max = 250) String name,
            @NotBlank @Size(max = 250) String issuer,
            @NotNull LocalDate obtainedDate,
            @NotNull LocalDate expiryDate,
            boolean roleRelevant,
            @NotBlank @Size(max = 500) String evidenceReference,
            @PositiveOrZero BigDecimal costEur,
            UUID replacesCertificationId,
            @Size(max = 4000) String justification) {}

    public record RejectCertification(@Size(max = 1000) String reason) {}
}
