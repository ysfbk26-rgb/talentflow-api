package com.talentflow_api.imports.handler;

import com.talentflow_api.ifcam.domain.PiforCode;
import com.talentflow_api.ifcam.domain.PiforCourseMapping;
import com.talentflow_api.ifcam.repository.PiforCodeRepository;
import com.talentflow_api.ifcam.repository.PiforCourseMappingRepository;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.parsing.CellValues;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.service.ChangeTracker;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.ImportSourceHandler;
import com.talentflow_api.imports.service.RowOutcome;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/** PIFOR_Course_Mapping: synthetic PIFOR code to catalogue course crosswalk, upserted by (PIFORCode, CourseID). */
@Component
public class PiforCourseMappingImportHandler implements ImportSourceHandler {

    private final PiforCourseMappingRepository mappings;
    private final PiforCodeRepository codes;
    private final ReferenceLookups lookups;

    public PiforCourseMappingImportHandler(
            PiforCourseMappingRepository mappings, PiforCodeRepository codes, ReferenceLookups lookups) {
        this.mappings = mappings;
        this.codes = codes;
        this.lookups = lookups;
    }

    @Override
    public ImportSourceType sourceType() {
        return ImportSourceType.PIFOR_MAPPING;
    }

    @Override
    public Set<String> requiredHeaders() {
        return Set.of("PIFORCode", "CourseID", "ProviderContentID", "InitialDeadlineDays");
    }

    @Override
    public RowOutcome importRow(SourceRecord record, ImportContext context) {
        String piforCode = record.require("PIFORCode").strip().toUpperCase(Locale.ROOT);
        String courseCode = record.require("CourseID");
        if (!context.firstOccurrence(piforCode + "|" + courseCode)) {
            return RowOutcome.duplicate(ImportDiagnosticCode.DUPLICATE_IN_FILE, piforCode + " repeated in file", null);
        }
        Integer days = CellValues.decimal(record, "InitialDeadlineDays") == null
                ? null
                : CellValues.decimal(record, "InitialDeadlineDays").intValueExact();
        if (days == null || days <= 0) {
            throw new InvalidRowException("InitialDeadlineDays must be a positive whole number");
        }
        PiforCode code = codes.findByCode(piforCode).orElseGet(() -> {
            PiforCode created = new PiforCode();
            created.setCode(piforCode);
            return codes.save(created);
        });
        PiforCourseMapping existing = mappings.findByPiforCodeId(code.getId()).stream()
                .filter(m -> m.getCourseCode().equals(courseCode))
                .findFirst()
                .orElse(null);
        boolean created = existing == null;
        PiforCourseMapping m = created ? new PiforCourseMapping() : existing;
        if (created) {
            m.setPiforCode(code);
            m.setCourseCode(courseCode);
        }
        ChangeTracker c = new ChangeTracker();
        c.set(
                m::getCourse,
                m::setCourse,
                lookups.courseByCode(courseCode, context).orElse(null));
        c.set(m::getProviderContentId, m::setProviderContentId, record.require("ProviderContentID"));
        c.set(m::getInitialDeadlineDays, m::setInitialDeadlineDays, days);
        c.set(m::getProvenance, m::setProvenance, record.get("Provenance"));
        if (!created && !c.changed()) {
            return RowOutcome.unchanged("PIFOR mapping " + piforCode);
        }
        mappings.save(m);
        String note = m.getCourse() == null ? " (course not yet in catalogue)" : "";
        return RowOutcome.imported((created ? "created " : "updated ") + piforCode + " -> " + courseCode + note);
    }
}
