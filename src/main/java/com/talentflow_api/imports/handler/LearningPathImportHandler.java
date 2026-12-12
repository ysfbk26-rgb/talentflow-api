package com.talentflow_api.imports.handler;

import com.talentflow_api.catalogue.domain.Course;
import com.talentflow_api.catalogue.domain.LearningPath;
import com.talentflow_api.catalogue.domain.LearningPathModule;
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
import java.util.Set;
import org.springframework.stereotype.Component;

/** Learning_Paths: one row per module; paths upserted by PathID, modules by (PathID, ModuleID). */
@Component
public class LearningPathImportHandler implements ImportSourceHandler {

    private final LearningPathRepository pathRepository;
    private final ReferenceLookups lookups;

    public LearningPathImportHandler(LearningPathRepository pathRepository, ReferenceLookups lookups) {
        this.pathRepository = pathRepository;
        this.lookups = lookups;
    }

    @Override
    public ImportSourceType sourceType() {
        return ImportSourceType.LEARNING_PATHS;
    }

    @Override
    public Set<String> requiredHeaders() {
        return Set.of("PathID", "PathName", "ModuleID", "CourseID", "Mandatory", "Sequence");
    }

    @Override
    public RowOutcome importRow(SourceRecord record, ImportContext context) {
        String pathCode = record.require("PathID");
        String moduleCode = record.require("ModuleID");
        Integer sequence = CellValues.integer(record, "Sequence");
        if (sequence == null || sequence < 1) {
            throw new InvalidRowException("Sequence must be a positive integer");
        }
        if (!context.firstOccurrence(pathCode + "|" + moduleCode)) {
            return RowOutcome.duplicate(ImportDiagnosticCode.DUPLICATE_IN_FILE, "Module repeated in file", null);
        }
        String courseCode = record.require("CourseID");
        Course course = lookups.courseByCode(courseCode, context)
                .orElseThrow(() -> new InvalidRowException(
                        ImportDiagnosticCode.UNKNOWN_COURSE, "CourseID " + courseCode + " is not in the catalogue"));

        LearningPath path = pathRepository.findByPathCode(pathCode).orElse(null);
        boolean pathCreated = path == null;
        if (pathCreated) {
            path = new LearningPath();
            path.setPathCode(pathCode);
        }
        ChangeTracker c = new ChangeTracker();
        LearningPath target = path;
        c.set(target::getName, target::setName, record.require("PathName"));

        LearningPathModule module = path.getModules().stream()
                .filter(existing -> existing.getModuleCode().equals(moduleCode))
                .findFirst()
                .orElse(null);
        boolean moduleCreated = module == null;
        if (moduleCreated) {
            module = new LearningPathModule();
            module.setLearningPath(path);
            module.setModuleCode(moduleCode);
            path.getModules().add(module);
            c.markChanged();
        }
        LearningPathModule m = module;
        c.set(m::getCourse, m::setCourse, course);
        c.set(m::isMandatory, m::setMandatory, Boolean.TRUE.equals(CellValues.bool(record, "Mandatory")));
        c.set(m::getSequenceNo, m::setSequenceNo, sequence);
        if (!c.changed()) {
            return RowOutcome.unchanged("Module " + pathCode + "/" + moduleCode);
        }
        pathRepository.saveAndFlush(path);
        return RowOutcome.imported((moduleCreated ? "created " : "updated ") + pathCode + "/" + moduleCode);
    }
}
