package com.talentflow_api.imports.handler;

import com.talentflow_api.catalogue.domain.LearningPath;
import com.talentflow_api.catalogue.domain.LearningPathAssignment;
import com.talentflow_api.catalogue.repository.LearningPathAssignmentRepository;
import com.talentflow_api.catalogue.repository.LearningPathRepository;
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
import java.time.LocalDate;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Learning_Path_Assignments: upserted by PathAssignmentID, employee matched by email only. */
@Component
public class LearningPathAssignmentImportHandler implements ImportSourceHandler {

    private final LearningPathAssignmentRepository assignmentRepository;
    private final LearningPathRepository pathRepository;
    private final ReferenceLookups lookups;

    public LearningPathAssignmentImportHandler(
            LearningPathAssignmentRepository assignmentRepository,
            LearningPathRepository pathRepository,
            ReferenceLookups lookups) {
        this.assignmentRepository = assignmentRepository;
        this.pathRepository = pathRepository;
        this.lookups = lookups;
    }

    @Override
    public ImportSourceType sourceType() {
        return ImportSourceType.LEARNING_PATH_ASSIGNMENTS;
    }

    @Override
    public Set<String> requiredHeaders() {
        return Set.of("PathAssignmentID", "EmployeeEmail", "PathID", "AssignedDate", "TargetDate", "Provenance");
    }

    @Override
    public RowOutcome importRow(SourceRecord record, ImportContext context) {
        String code = record.require("PathAssignmentID");
        if (!context.firstOccurrence(code)) {
            return RowOutcome.duplicate(ImportDiagnosticCode.DUPLICATE_IN_FILE, code + " repeated in file", null);
        }
        Employee employee = EmployeeRows.requireEmployee(record.get("EmployeeEmail"), lookups, context);
        String pathCode = record.require("PathID");
        LearningPath path = pathRepository
                .findByPathCode(pathCode)
                .orElseThrow(() -> new InvalidRowException(
                        ImportDiagnosticCode.UNKNOWN_LEARNING_PATH, "PathID " + pathCode + " is not imported"));
        LocalDate assigned = CellValues.date(record, "AssignedDate");
        if (assigned == null) {
            throw new InvalidRowException("AssignedDate is required");
        }
        LearningPathAssignment assignment =
                assignmentRepository.findByAssignmentCode(code).orElse(null);
        boolean created = assignment == null;
        if (created) {
            assignment = new LearningPathAssignment();
            assignment.setAssignmentCode(code);
        }
        LearningPathAssignment a = assignment;
        ChangeTracker c = new ChangeTracker();
        c.set(a::getEmployee, a::setEmployee, employee);
        c.set(a::getLearningPath, a::setLearningPath, path);
        c.set(a::getAssignedDate, a::setAssignedDate, assigned);
        c.set(a::getTargetDate, a::setTargetDate, CellValues.date(record, "TargetDate"));
        c.set(a::getProvenance, a::setProvenance, record.get("Provenance"));
        if (!created && !c.changed()) {
            return RowOutcome.unchanged("Path assignment " + code);
        }
        assignmentRepository.save(a);
        return RowOutcome.imported((created ? "created " : "updated ") + code);
    }
}
