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
import com.talentflow_api.requests.domain.AssignmentType;
import com.talentflow_api.requests.domain.RecommendationResponse;
import com.talentflow_api.requests.domain.TrainingAssignment;
import com.talentflow_api.requests.repository.TrainingAssignmentRepository;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Training_Assignments: mandatory, recommended and voluntary employee/course assignments, upserted by AssignmentID.
 * Only MANDATORY rows (which require a TargetDate) create compliance obligations.
 */
@Component
public class TrainingAssignmentImportHandler implements ImportSourceHandler {

    private final TrainingAssignmentRepository repository;
    private final ReferenceLookups lookups;

    public TrainingAssignmentImportHandler(TrainingAssignmentRepository repository, ReferenceLookups lookups) {
        this.repository = repository;
        this.lookups = lookups;
    }

    @Override
    public ImportSourceType sourceType() {
        return ImportSourceType.ASSIGNMENTS;
    }

    @Override
    public Set<String> requiredHeaders() {
        return Set.of("AssignmentID", "EmployeeEmail", "CourseID", "Type", "AssignedDate", "TargetDate");
    }

    @Override
    public RowOutcome importRow(SourceRecord record, ImportContext context) {
        String code = record.require("AssignmentID");
        if (!context.firstOccurrence(code)) {
            return RowOutcome.duplicate(ImportDiagnosticCode.DUPLICATE_IN_FILE, code + " repeated in file", null);
        }
        Employee employee = EmployeeRows.requireEmployee(record.get("EmployeeEmail"), lookups, context);
        String courseCode = record.require("CourseID");
        Course course = lookups.courseByCode(courseCode, context)
                .orElseThrow(() -> new InvalidRowException("CourseID " + courseCode + " is not in the catalogue"));
        AssignmentType type = type(record.require("Type"));
        LocalDate assigned = CellValues.date(record, "AssignedDate");
        if (assigned == null) {
            throw new InvalidRowException("AssignedDate is required");
        }
        LocalDate target = CellValues.date(record, "TargetDate");
        if (type == AssignmentType.MANDATORY && target == null) {
            throw new InvalidRowException("A mandatory assignment requires a TargetDate");
        }
        TrainingAssignment existing = repository.findByAssignmentCode(code).orElse(null);
        boolean created = existing == null;
        TrainingAssignment a = created ? new TrainingAssignment() : existing;
        if (created) {
            a.setAssignmentCode(code);
        }
        ChangeTracker c = new ChangeTracker();
        c.set(a::getEmployee, a::setEmployee, employee);
        c.set(a::getCourse, a::setCourse, course);
        c.set(a::getAssignmentType, a::setAssignmentType, type);
        c.set(a::getAssignedDate, a::setAssignedDate, assigned);
        c.set(a::getTargetDate, a::setTargetDate, target);
        if (type == AssignmentType.RECOMMENDATION) {
            if (a.getRecommendationResponse() == null) {
                c.set(a::getRecommendationResponse, a::setRecommendationResponse, RecommendationResponse.PENDING);
            }
        } else {
            c.set(a::getRecommendationResponse, a::setRecommendationResponse, null);
        }
        c.set(a::getProvenance, a::setProvenance, truncate(record.get("Provenance"), 250));
        if (!created && !c.changed()) {
            return RowOutcome.unchanged("Assignment " + code);
        }
        repository.save(a);
        return RowOutcome.imported((created ? "created " : "updated ") + code + " (" + type + ")");
    }

    static AssignmentType type(String value) {
        return switch (value.strip().toLowerCase(Locale.ROOT)) {
            case "mandatory" -> AssignmentType.MANDATORY;
            case "recommendation", "recommended" -> AssignmentType.RECOMMENDATION;
            case "voluntary" -> AssignmentType.VOLUNTARY;
            default -> throw new InvalidRowException("Unknown assignment Type " + value);
        };
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
