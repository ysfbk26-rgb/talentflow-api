package com.talentflow_api.imports.handler;

import com.talentflow_api.catalogue.domain.Course;
import com.talentflow_api.catalogue.domain.LearningProvider;
import com.talentflow_api.catalogue.repository.CourseRepository;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.parsing.CellValues;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.service.ChangeTracker;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.ImportSourceHandler;
import com.talentflow_api.imports.service.RowOutcome;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Training_Catalogue: courses upserted by CourseID; (Provider, ProviderContentID) must stay unique. */
@Component
public class CatalogueImportHandler implements ImportSourceHandler {

    private final CourseRepository courseRepository;
    private final ReferenceLookups lookups;

    public CatalogueImportHandler(CourseRepository courseRepository, ReferenceLookups lookups) {
        this.courseRepository = courseRepository;
        this.lookups = lookups;
    }

    @Override
    public ImportSourceType sourceType() {
        return ImportSourceType.CATALOGUE;
    }

    @Override
    public Set<String> requiredHeaders() {
        return Set.of(
                "CourseID",
                "Provider",
                "ProviderContentID",
                "Title",
                "Category",
                "DurationHours",
                "CostEUR",
                "Active",
                "ExternalURL",
                "URLProvenance");
    }

    @Override
    public RowOutcome importRow(SourceRecord record, ImportContext context) {
        String courseCode = record.require("CourseID");
        LearningProvider provider = lookups.providerFromLabel(record.require("Provider"), context);
        String contentId = record.require("ProviderContentID");
        if (!context.firstOccurrence(courseCode) || !context.firstOccurrence(provider.getCode() + "|" + contentId)) {
            return RowOutcome.duplicate(
                    ImportDiagnosticCode.DUPLICATE_IN_FILE, "Course " + courseCode + " repeated in file", null);
        }
        BigDecimal duration = CellValues.scaled(CellValues.decimal(record, "DurationHours"));
        BigDecimal cost = CellValues.decimal(record, "CostEUR");
        cost = cost == null ? BigDecimal.ZERO.setScale(2) : cost.setScale(2, RoundingMode.HALF_UP);
        if (cost.signum() < 0 || (duration != null && duration.signum() < 0)) {
            throw new InvalidRowException(ImportDiagnosticCode.OUT_OF_RANGE, "Cost and duration must be >= 0");
        }
        boolean active = Boolean.TRUE.equals(CellValues.bool(record, "Active"));
        String url = record.get("ExternalURL");
        if (active && url == null) {
            throw new InvalidRowException("An active course requires an ExternalURL");
        }

        Course course = courseRepository.findByCourseCode(courseCode).orElse(null);
        boolean created = course == null;
        if (created) {
            course = new Course();
            course.setCourseCode(courseCode);
        }
        courseRepository
                .findByProviderIdAndProviderContentId(provider.getId(), contentId)
                .filter(other -> !other.getCourseCode().equals(courseCode))
                .ifPresent(other -> {
                    throw new InvalidRowException(
                            ImportDiagnosticCode.INVALID_ROW,
                            "Provider content " + contentId + " already belongs to course " + other.getCourseCode());
                });
        ChangeTracker c = new ChangeTracker();
        Course target = course;
        c.set(target::getProvider, target::setProvider, provider);
        c.set(target::getProviderContentId, target::setProviderContentId, contentId);
        c.set(target::getTitle, target::setTitle, record.require("Title"));
        c.set(target::getCategory, target::setCategory, record.require("Category"));
        c.set(target::getDurationHours, target::setDurationHours, duration);
        c.set(target::getCostEur, target::setCostEur, cost);
        c.set(target::isActive, target::setActive, active);
        c.set(target::getExternalUrl, target::setExternalUrl, url);
        c.set(target::getUrlProvenance, target::setUrlProvenance, record.get("URLProvenance"));
        if (!created && !c.changed()) {
            return RowOutcome.unchanged("Course " + courseCode);
        }
        courseRepository.save(course);
        return RowOutcome.imported((created ? "created " : "updated ") + courseCode);
    }
}
