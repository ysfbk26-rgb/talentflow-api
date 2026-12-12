package com.talentflow_api.imports.handler;

import com.talentflow_api.catalogue.domain.LearningProvider;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.domain.PlatformAccess;
import com.talentflow_api.imports.domain.PlatformAccessState;
import com.talentflow_api.imports.parsing.CellValues;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.repository.PlatformAccessRepository;
import com.talentflow_api.imports.service.ChangeTracker;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.ImportSourceHandler;
import com.talentflow_api.imports.service.RowOutcome;
import com.talentflow_api.organization.domain.Employee;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Platform_Access: entitlement per employee/provider, upserted by AccessID. Missing entitlement means UNKNOWN. */
@Component
public class PlatformAccessImportHandler implements ImportSourceHandler {

    private final PlatformAccessRepository accessRepository;
    private final ReferenceLookups lookups;

    public PlatformAccessImportHandler(PlatformAccessRepository accessRepository, ReferenceLookups lookups) {
        this.accessRepository = accessRepository;
        this.lookups = lookups;
    }

    @Override
    public ImportSourceType sourceType() {
        return ImportSourceType.PLATFORM_ACCESS;
    }

    @Override
    public Set<String> requiredHeaders() {
        return Set.of("AccessID", "EmployeeEmail", "Provider", "State", "RenewalDate", "Provenance");
    }

    @Override
    public RowOutcome importRow(SourceRecord record, ImportContext context) {
        String code = record.require("AccessID");
        if (!context.firstOccurrence(code)) {
            return RowOutcome.duplicate(ImportDiagnosticCode.DUPLICATE_IN_FILE, code + " repeated in file", null);
        }
        Employee employee = EmployeeRows.requireEmployee(record.get("EmployeeEmail"), lookups, context);
        LearningProvider provider = lookups.providerFromLabel(record.require("Provider"), context);
        accessRepository
                .findByEmployeeIdAndProviderId(employee.getId(), provider.getId())
                .filter(other -> !other.getAccessCode().equals(code))
                .ifPresent(other -> {
                    throw new InvalidRowException(
                            ImportDiagnosticCode.ACCESS_CONFLICT,
                            "Employee already has access " + other.getAccessCode() + " for " + provider.getCode());
                });
        PlatformAccess access = accessRepository.findByAccessCode(code).orElse(null);
        boolean created = access == null;
        if (created) {
            access = new PlatformAccess();
            access.setAccessCode(code);
        }
        PlatformAccess a = access;
        ChangeTracker c = new ChangeTracker();
        c.set(a::getEmployee, a::setEmployee, employee);
        c.set(a::getProvider, a::setProvider, provider);
        c.set(a::getState, a::setState, state(record.get("State")));
        c.set(a::getRenewalDate, a::setRenewalDate, CellValues.date(record, "RenewalDate"));
        c.set(a::getProvenance, a::setProvenance, record.get("Provenance"));
        if (!created && !c.changed()) {
            return RowOutcome.unchanged("Platform access " + code);
        }
        accessRepository.save(a);
        return RowOutcome.imported((created ? "created " : "updated ") + code);
    }

    static PlatformAccessState state(String value) {
        if (value == null) {
            return PlatformAccessState.UNKNOWN;
        }
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "active" -> PlatformAccessState.ACTIVE;
            case "inactive" -> PlatformAccessState.INACTIVE;
            default -> PlatformAccessState.UNKNOWN;
        };
    }
}
