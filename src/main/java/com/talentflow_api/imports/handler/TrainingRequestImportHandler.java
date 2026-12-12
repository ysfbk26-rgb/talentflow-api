package com.talentflow_api.imports.handler;

import com.talentflow_api.catalogue.domain.Course;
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
import com.talentflow_api.requests.domain.RequestState;
import com.talentflow_api.requests.domain.TrainingRequest;
import com.talentflow_api.requests.repository.TrainingApprovalRepository;
import com.talentflow_api.requests.repository.TrainingRequestRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Training_Requests.csv, upserted by RequestID. The file's state seeds new requests; a request that already has live
 * (person-attributed) decisions keeps its workflow state on re-import. Never creates notifications.
 */
@Component
public class TrainingRequestImportHandler implements ImportSourceHandler {

    private final TrainingRequestRepository repository;
    private final TrainingApprovalRepository approvals;
    private final ReferenceLookups lookups;

    public TrainingRequestImportHandler(
            TrainingRequestRepository repository, TrainingApprovalRepository approvals, ReferenceLookups lookups) {
        this.repository = repository;
        this.approvals = approvals;
        this.lookups = lookups;
    }

    @Override
    public ImportSourceType sourceType() {
        return ImportSourceType.REQUESTS;
    }

    @Override
    public Set<String> requiredHeaders() {
        return Set.of("RequestID", "EmployeeEmail", "CourseID", "RequestDate", "CostEUR", "State", "Justification");
    }

    @Override
    public RowOutcome importRow(SourceRecord record, ImportContext context) {
        String code = record.require("RequestID");
        if (!context.firstOccurrence(code)) {
            return RowOutcome.duplicate(ImportDiagnosticCode.DUPLICATE_IN_FILE, code + " repeated in file", null);
        }
        Employee employee = EmployeeRows.requireEmployee(record.get("EmployeeEmail"), lookups, context);
        String courseCode = record.require("CourseID");
        Course course = lookups.courseByCode(courseCode, context)
                .orElseThrow(() -> new InvalidRowException(
                        ImportDiagnosticCode.UNKNOWN_COURSE, "CourseID " + courseCode + " is not in the catalogue"));
        LocalDate date = CellValues.date(record, "RequestDate");
        if (date == null) {
            throw new InvalidRowException("RequestDate is required");
        }
        BigDecimal cost = CellValues.decimal(record, "CostEUR");
        if (cost == null || cost.signum() < 0) {
            throw new InvalidRowException(ImportDiagnosticCode.OUT_OF_RANGE, "CostEUR must be >= 0");
        }
        cost = cost.setScale(2, RoundingMode.HALF_UP);
        String currency = record.get("Currency");
        if (currency != null && !currency.isBlank() && !"EUR".equalsIgnoreCase(currency.strip())) {
            throw new InvalidRowException("Only EUR requests are supported, got " + currency);
        }
        RequestState state = state(record.require("State"));
        TrainingRequest existing = repository.findByRequestCode(code).orElse(null);
        boolean created = existing == null;
        TrainingRequest r = created ? new TrainingRequest() : existing;
        if (created) {
            r.setRequestCode(code);
            r.setCurrency("EUR");
        }
        ChangeTracker c = new ChangeTracker();
        c.set(r::getEmployee, r::setEmployee, employee);
        c.set(r::getCourse, r::setCourse, course);
        c.set(r::getRequestDate, r::setRequestDate, date);
        if (r.getCostEur() == null || r.getCostEur().compareTo(cost) != 0) {
            c.set(r::getCostEur, r::setCostEur, cost);
        }
        BigDecimal duration = course.getDurationHours();
        if (duration != null
                && (r.getDurationHours() == null || r.getDurationHours().compareTo(duration) != 0)) {
            c.set(r::getDurationHours, r::setDurationHours, duration);
        }
        c.set(r::getJustification, r::setJustification, record.require("Justification"));
        boolean live = !created && approvals.existsByRequestIdAndApproverIsNotNull(r.getId());
        if (!live) {
            c.set(r::getState, r::setState, state);
        }
        String provenance = record.get("Provenance");
        c.set(r::getProvenance, r::setProvenance, provenance == null ? null : truncate(provenance, 250));
        if (!created && !c.changed()) {
            return RowOutcome.unchanged("Request " + code);
        }
        repository.save(r);
        return RowOutcome.imported((created ? "created " : "updated ") + code + " (" + r.getState() + ")");
    }

    static RequestState state(String value) {
        return switch (value.strip().toLowerCase(Locale.ROOT)) {
            case "pending" -> RequestState.PENDING;
            case "approved" -> RequestState.APPROVED;
            case "rejected" -> RequestState.REJECTED;
            default -> throw new InvalidRowException("Unknown State " + value);
        };
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
