package com.talentflow_api.imports.handler;

import com.talentflow_api.certifications.domain.Certification;
import com.talentflow_api.certifications.domain.CertificationValidationState;
import com.talentflow_api.certifications.repository.CertificationRepository;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.parsing.CellValues;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.service.ChangeTracker;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.ImportSourceHandler;
import com.talentflow_api.imports.service.RowOutcome;
import com.talentflow_api.organization.domain.Employee;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Certifications fixture, upserted by CertificationID. Seeded validated records take their validation instant from
 * the obtained date so the reference-date rules see them as validated before the baseline.
 */
@Component
public class CertificationImportHandler implements ImportSourceHandler {

    private final CertificationRepository repository;
    private final ReferenceLookups lookups;

    public CertificationImportHandler(CertificationRepository repository, ReferenceLookups lookups) {
        this.repository = repository;
        this.lookups = lookups;
    }

    @Override
    public ImportSourceType sourceType() {
        return ImportSourceType.CERTIFICATIONS;
    }

    @Override
    public Set<String> requiredHeaders() {
        return Set.of(
                "CertificationID",
                "EmployeeEmail",
                "Name",
                "Issuer",
                "ObtainedDate",
                "ExpirationDate",
                "RoleRelevant",
                "ValidationState",
                "EvidenceReference");
    }

    @Override
    public RowOutcome importRow(SourceRecord record, ImportContext context) {
        String code = record.require("CertificationID");
        if (!context.firstOccurrence(code)) {
            return RowOutcome.duplicate(ImportDiagnosticCode.DUPLICATE_IN_FILE, code + " repeated in file", null);
        }
        Employee employee = EmployeeRows.requireEmployee(record.get("EmployeeEmail"), lookups, context);
        LocalDate obtained = CellValues.date(record, "ObtainedDate");
        LocalDate expiry = CellValues.date(record, "ExpirationDate");
        if (obtained == null || expiry == null) {
            throw new InvalidRowException("ObtainedDate and ExpirationDate are required");
        }
        if (expiry.isBefore(obtained)) {
            throw new InvalidRowException("ExpirationDate is before ObtainedDate");
        }
        CertificationValidationState state = state(record.require("ValidationState"));
        BigDecimal cost = CellValues.decimal(record, "CostEUR");
        Map<String, Certification> known = context.state("cert.byCode", () -> {
            Map<String, Certification> map = new java.util.HashMap<>();
            repository.findAllWithEmployee().forEach(item -> map.put(item.getCertificationCode(), item));
            return map;
        });
        Certification existing = known.get(code);
        boolean created = existing == null;
        Certification x = created ? new Certification() : existing;
        if (created) {
            x.setCertificationCode(code);
            x.setCurrency("EUR");
        }
        ChangeTracker c = new ChangeTracker();
        c.set(x::getEmployee, x::setEmployee, employee);
        c.set(x::getName, x::setName, record.require("Name"));
        c.set(x::getIssuer, x::setIssuer, record.require("Issuer"));
        c.set(x::getObtainedDate, x::setObtainedDate, obtained);
        c.set(x::getExpiryDate, x::setExpiryDate, expiry);
        c.set(x::isRoleRelevant, x::setRoleRelevant, bool(record.get("RoleRelevant")));
        c.set(x::getValidationState, x::setValidationState, state);
        Instant validatedAt = state == CertificationValidationState.VALIDATED
                ? obtained.atStartOfDay().toInstant(ZoneOffset.UTC)
                : null;
        c.set(x::getValidatedAt, x::setValidatedAt, validatedAt);
        c.set(x::getEvidenceReference, x::setEvidenceReference, record.require("EvidenceReference"));
        BigDecimal resolvedCost =
                cost == null ? BigDecimal.ZERO.setScale(2) : cost.setScale(2, java.math.RoundingMode.HALF_UP);
        if (x.getCostEur() == null || x.getCostEur().compareTo(resolvedCost) != 0) {
            c.set(x::getCostEur, x::setCostEur, resolvedCost);
        }
        String provenance = record.get("Provenance");
        c.set(
                x::getProvenance,
                x::setProvenance,
                provenance == null || provenance.length() <= 500 ? provenance : provenance.substring(0, 500));
        if (!created && !c.changed()) {
            return RowOutcome.unchanged("Certification " + code);
        }
        repository.save(x);
        known.put(code, x);
        return RowOutcome.imported((created ? "created " : "updated ") + code + " (" + state + ")");
    }

    static boolean bool(String value) {
        return value != null && (value.equalsIgnoreCase("true") || value.equals("1") || value.equalsIgnoreCase("yes"));
    }

    static CertificationValidationState state(String value) {
        return switch (value.strip().toLowerCase(Locale.ROOT)) {
            case "validated" -> CertificationValidationState.VALIDATED;
            case "pending" -> CertificationValidationState.PENDING;
            case "rejected" -> CertificationValidationState.REJECTED;
            default -> throw new InvalidRowException("Unknown ValidationState " + value);
        };
    }
}
