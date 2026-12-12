package com.talentflow_api.imports.handler;

import com.talentflow_api.catalogue.domain.Course;
import com.talentflow_api.catalogue.domain.LearningProvider;
import com.talentflow_api.catalogue.domain.ProviderCode;
import com.talentflow_api.catalogue.repository.CourseRepository;
import com.talentflow_api.catalogue.repository.LearningProviderRepository;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import com.talentflow_api.organization.service.IdentityMatch;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Per-batch cached lookups shared by the handlers (providers, courses, email identities). */
@Component
public class ReferenceLookups {

    private final LearningProviderRepository providerRepository;
    private final CourseRepository courseRepository;
    private final EmployeeIdentityResolver identityResolver;

    public ReferenceLookups(
            LearningProviderRepository providerRepository,
            CourseRepository courseRepository,
            EmployeeIdentityResolver identityResolver) {
        this.providerRepository = providerRepository;
        this.courseRepository = courseRepository;
        this.identityResolver = identityResolver;
    }

    public LearningProvider provider(ProviderCode code, ImportContext context) {
        Map<ProviderCode, LearningProvider> cache = context.state("lookup.providers", HashMap::new);
        return cache.computeIfAbsent(
                code,
                key -> providerRepository
                        .findByCode(key)
                        .orElseThrow(() -> new IllegalStateException("Learning provider " + key + " is not seeded")));
    }

    public LearningProvider providerFromLabel(String label, ImportContext context) {
        ProviderCode code = ProviderCode.fromSourceLabel(label)
                .orElseThrow(() -> new InvalidRowException(
                        ImportDiagnosticCode.UNKNOWN_PROVIDER, "Provider '" + label + "' is not supported"));
        return provider(code, context);
    }

    public Optional<Course> courseByCode(String courseCode, ImportContext context) {
        if (courseCode == null) {
            return Optional.empty();
        }
        Map<String, Optional<Course>> cache = context.state("lookup.coursesByCode", HashMap::new);
        return cache.computeIfAbsent(courseCode, courseRepository::findByCourseCode);
    }

    public Optional<Course> courseByContent(LearningProvider provider, String contentId, ImportContext context) {
        if (contentId == null) {
            return Optional.empty();
        }
        Map<String, Optional<Course>> cache = context.state("lookup.coursesByContent", HashMap::new);
        return cache.computeIfAbsent(
                provider.getCode() + "|" + contentId,
                key -> courseRepository.findByProviderIdAndProviderContentId(provider.getId(), contentId));
    }

    public IdentityMatch identity(String normalizedEmail, ImportContext context) {
        Map<String, IdentityMatch> cache = context.state("lookup.identities", HashMap::new);
        String key = normalizedEmail == null ? "" : normalizedEmail;
        return cache.computeIfAbsent(key, ignored -> identityResolver.resolve(normalizedEmail));
    }
}
