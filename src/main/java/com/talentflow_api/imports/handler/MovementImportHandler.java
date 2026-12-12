package com.talentflow_api.imports.handler;

import com.talentflow_api.common.text.Emails;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.parsing.CellValues;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.ImportSourceHandler;
import com.talentflow_api.imports.service.RowOutcome;
import com.talentflow_api.organization.domain.EmployeeMovement;
import com.talentflow_api.organization.domain.MovementScenario;
import com.talentflow_api.organization.repository.EmployeeMovementRepository;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Employee_Movements.csv: upserts one movement per MovementID (the idempotency key). Importing never applies a
 * movement; {@code POST /api/v1/movements/apply} or an IFCAM sync applies due movements exactly once.
 */
@Component
public class MovementImportHandler implements ImportSourceHandler {

    private final EmployeeMovementRepository movements;
    private final EmployeeIdentityResolver identities;
    private final ObjectMapper mapper;

    public MovementImportHandler(
            EmployeeMovementRepository movements, EmployeeIdentityResolver identities, ObjectMapper mapper) {
        this.movements = movements;
        this.identities = identities;
        this.mapper = mapper;
    }

    @Override
    public ImportSourceType sourceType() {
        return ImportSourceType.MOVEMENTS;
    }

    @Override
    public Set<String> requiredHeaders() {
        return Set.of("MovementID", "Scenario", "EffectiveDate", "BeforeJSON", "AfterJSON");
    }

    public static MovementScenario scenario(String label) {
        String key = label.strip().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        try {
            return MovementScenario.valueOf(key);
        } catch (IllegalArgumentException e) {
            throw new InvalidRowException("Scenario '" + label + "' is not a supported movement scenario");
        }
    }

    @Override
    public RowOutcome importRow(SourceRecord record, ImportContext context) {
        String code = record.require("MovementID");
        if (!context.firstOccurrence(code)) {
            return RowOutcome.duplicate(ImportDiagnosticCode.DUPLICATE_IN_FILE, code + " repeated in file", null);
        }
        MovementScenario scenario = scenario(record.require("Scenario"));
        LocalDate effective = CellValues.date(record, "EffectiveDate");
        if (effective == null) {
            throw new InvalidRowException("EffectiveDate is required");
        }
        String before = json(record.get("BeforeJSON"), "BeforeJSON");
        String after = json(record.get("AfterJSON"), "AfterJSON");
        String emailBefore = Emails.normalizeOrNull(record.get("EmployeeEmailBefore"));
        String externalBefore = record.get("EmployeeExternalIDBefore");
        EmployeeMovement m = movements.findByMovementCode(code).orElse(null);
        boolean created = m == null;
        if (created) {
            m = new EmployeeMovement();
            m.setMovementCode(code);
        }
        boolean changed = created
                || m.getScenario() != scenario
                || !Objects.equals(m.getEffectiveDate(), effective)
                || !Objects.equals(m.getEmployeeEmailBefore(), emailBefore)
                || !Objects.equals(m.getEmployeeExternalIdBefore(), externalBefore)
                || !sameJson(m.getBeforeState(), before)
                || !sameJson(m.getAfterState(), after);
        if (m.getEmployee() == null && emailBefore != null) {
            identities.findUnique(emailBefore).ifPresent(m::setEmployee);
            changed |= m.getEmployee() != null;
        }
        if (!changed) {
            return RowOutcome.unchanged("Movement " + code);
        }
        if (!created && m.getProcessedAt() != null) {
            return RowOutcome.rejected(
                    ImportDiagnosticCode.DUPLICATE_SKIPPED,
                    "Movement " + code + " was already applied; its definition is immutable once processed");
        }
        m.setScenario(scenario);
        m.setEffectiveDate(effective);
        m.setEmployeeEmailBefore(emailBefore);
        m.setEmployeeExternalIdBefore(externalBefore);
        m.setBeforeState(before);
        m.setAfterState(after);
        String provenance = context.provenance(record.rowNumber())
                + (record.get("Provenance") == null ? "" : " | " + record.get("Provenance"));
        m.setProvenance(provenance.length() > 250 ? provenance.substring(0, 250) : provenance);
        movements.save(m);
        return RowOutcome.imported((created ? "created " : "updated ") + code + " " + scenario);
    }

    private String json(String raw, String column) {
        String value = raw == null ? "{}" : raw;
        try {
            Object parsed = mapper.readValue(value, Map.class);
            return mapper.writeValueAsString(parsed);
        } catch (RuntimeException e) {
            throw new InvalidRowException(column + " is not a JSON object");
        }
    }

    private boolean sameJson(String a, String b) {
        if (a == null || b == null) {
            return Objects.equals(a, b);
        }
        try {
            return mapper.readValue(a, Map.class).equals(mapper.readValue(b, Map.class));
        } catch (RuntimeException e) {
            return false;
        }
    }
}
