package com.talentflow_api.imports.handler;

import com.talentflow_api.catalogue.domain.Course;
import com.talentflow_api.catalogue.domain.LearningProvider;
import com.talentflow_api.imports.domain.LearningActivity;
import com.talentflow_api.imports.repository.LearningActivityRepository;
import com.talentflow_api.imports.service.ChangeTracker;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.RowOutcome;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.service.IdentityMatch;
import com.talentflow_api.requests.domain.TrainingRequest;
import com.talentflow_api.requests.repository.TrainingRequestRepository;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Idempotent persistence of learning activities by (provider, origin, natural key). Employees are matched by email
 * only; unmatched or ambiguous rows are still kept (with {@code unresolvedEmail}) for historical provider views but
 * reported as UNMATCHED/AMBIGUOUS so they never count in employee KPIs.
 */
@Component
public class LearningActivityWriter {

    private final LearningActivityRepository activityRepository;
    private final TrainingRequestRepository requestRepository;
    private final ReferenceLookups lookups;

    public LearningActivityWriter(
            LearningActivityRepository activityRepository,
            TrainingRequestRepository requestRepository,
            ReferenceLookups lookups) {
        this.activityRepository = activityRepository;
        this.requestRepository = requestRepository;
        this.lookups = lookups;
    }

    public RowOutcome write(ActivityData data, int rowNumber, ImportContext context) {
        if (!context.firstOccurrence(data.provider() + "|" + data.origin() + "|" + data.naturalKey())) {
            return RowOutcome.duplicate(
                    ImportDiagnosticCode.DUPLICATE_IN_FILE, "Same activity key appears earlier in this file", null);
        }
        LearningProvider provider = lookups.provider(data.provider(), context);
        IdentityMatch identity = lookups.identity(data.email(), context);
        if (identity instanceof IdentityMatch.MissingEmail) {
            throw new com.talentflow_api.imports.parsing.InvalidRowException("The row has no email");
        }
        Employee employee = identity instanceof IdentityMatch.Matched matched ? matched.employee() : null;

        Optional<Course> course = data.courseCode() != null
                ? lookups.courseByCode(data.courseCode(), context)
                : lookups.courseByContent(provider, data.catalogueContentId(), context);
        TrainingRequest request = request(data.requestCode(), context);

        LearningActivity activity = activities(provider, data, context).get(data.naturalKey());
        boolean created = activity == null;
        if (created) {
            activity = new LearningActivity();
            activity.setProvider(provider);
            activity.setActivityOrigin(data.origin());
            activity.setSourceNaturalKey(data.naturalKey());
        }
        ChangeTracker c = new ChangeTracker();
        apply(activity, data, employee, course.orElse(null), request, c);
        if (created || c.changed()) {
            activity.setImportBatch(context.batch());
            activity.setProvenance(context.provenance(rowNumber));
            activity = activityRepository.save(activity);
            activities(provider, data, context).put(data.naturalKey(), activity);
        }

        return switch (identity) {
            case IdentityMatch.Unmatched unmatched ->
                RowOutcome.unmatched(
                        "Email " + unmatched.normalizedEmail() + " matches no employee; activity kept unresolved",
                        activity);
            case IdentityMatch.Ambiguous ambiguous ->
                RowOutcome.ambiguous(
                        "Email " + ambiguous.normalizedEmail() + " matches " + ambiguous.candidates()
                                + " employees; activity kept unresolved",
                        activity);
            default -> resolvedOutcome(data, created, c.changed(), course.isPresent(), request, activity);
        };
    }

    private static RowOutcome resolvedOutcome(
            ActivityData data,
            boolean created,
            boolean changed,
            boolean courseFound,
            TrainingRequest request,
            LearningActivity activity) {
        if (!created && !changed) {
            return RowOutcome.duplicate(
                    ImportDiagnosticCode.DUPLICATE_SKIPPED, "Activity already imported; nothing changed", activity);
        }
        String verb = created ? "created" : "updated";
        if (data.requestCode() != null && request == null) {
            return RowOutcome.importedWithWarning(
                    ImportDiagnosticCode.REQUEST_NOT_FOUND,
                    verb + "; RequestID " + data.requestCode() + " is not imported yet",
                    activity);
        }
        if (!courseFound) {
            return RowOutcome.importedWithWarning(
                    ImportDiagnosticCode.COURSE_NOT_IN_CATALOGUE,
                    verb + "; content " + (data.courseCode() != null ? data.courseCode() : data.catalogueContentId())
                            + " is not in the catalogue",
                    activity);
        }
        return RowOutcome.imported(verb + " activity", activity);
    }

    private static void apply(
            LearningActivity a,
            ActivityData d,
            Employee employee,
            Course course,
            TrainingRequest request,
            ChangeTracker c) {
        c.set(a::getEmployee, a::setEmployee, employee);
        c.set(a::getUnresolvedEmail, a::setUnresolvedEmail, employee == null ? d.email() : null);
        c.set(a::getCourse, a::setCourse, course);
        c.set(a::getRequest, a::setRequest, request);
        c.set(a::getProviderContentId, a::setProviderContentId, d.providerContentId());
        c.set(a::getContentName, a::setContentName, truncate(d.contentName(), 500));
        c.set(a::getContentType, a::setContentType, truncate(d.contentType(), 64));
        c.set(a::getProgressPercent, a::setProgressPercent, d.progressPercent());
        c.set(a::getRawProgressValue, a::setRawProgressValue, truncate(d.rawProgressValue(), 32));
        c.set(a::isCompleted, a::setCompleted, d.completed());
        c.set(a::getCompletionAt, a::setCompletionAt, d.completionAt());
        c.set(a::getActivityDate, a::setActivityDate, d.activityDate());
        c.set(a::getSpentHours, a::setSpentHours, d.spentHours());
        c.set(a::getEstimatedDurationHours, a::setEstimatedDurationHours, d.estimatedDurationHours());
        c.set(a::getRegistrationStart, a::setRegistrationStart, d.registrationStart());
        c.set(a::getRegistrationEnd, a::setRegistrationEnd, d.registrationEnd());
        c.set(a::getFirstCompletionAt, a::setFirstCompletionAt, d.firstCompletionAt());
        c.set(a::getSuccessFlag, a::setSuccessFlag, truncate(d.successFlag(), 16));
        c.set(a::getGroupingCode, a::setGroupingCode, truncate(d.groupingCode(), 64));
        c.set(a::getSessionName, a::setSessionName, truncate(d.sessionName(), 500));
        c.set(a::getExternalSubjectId, a::setExternalSubjectId, truncate(d.externalSubjectId(), 128));
    }

    private Map<String, LearningActivity> activities(
            LearningProvider provider, ActivityData data, ImportContext context) {
        String key = "lookup.activities." + provider.getId() + "|" + data.origin();
        return context.state(key, () -> {
            Map<String, LearningActivity> byKey = new HashMap<>();
            for (LearningActivity activity :
                    activityRepository.findByProviderIdAndActivityOrigin(provider.getId(), data.origin())) {
                byKey.put(activity.getSourceNaturalKey(), activity);
            }
            return byKey;
        });
    }

    private TrainingRequest request(String requestCode, ImportContext context) {
        if (requestCode == null) {
            return null;
        }
        Map<String, TrainingRequest> byCode = context.state("lookup.requests", () -> {
            Map<String, TrainingRequest> map = new HashMap<>();
            requestRepository.findAll().forEach(request -> map.put(request.getRequestCode(), request));
            return map;
        });
        return byCode.get(requestCode);
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
