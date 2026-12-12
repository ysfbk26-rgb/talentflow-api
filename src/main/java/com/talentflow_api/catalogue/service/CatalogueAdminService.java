package com.talentflow_api.catalogue.service;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.talentflow_api.catalogue.domain.Course;
import com.talentflow_api.catalogue.domain.LearningProvider;
import com.talentflow_api.catalogue.domain.ProviderCode;
import com.talentflow_api.catalogue.repository.CourseRepository;
import com.talentflow_api.catalogue.repository.LearningProviderRepository;
import com.talentflow_api.catalogue.service.CatalogueDtos.CourseDto;
import com.talentflow_api.common.audit.AuditRecord;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Training-only catalogue maintenance (AT10). Deactivation only flips {@code active}: existing assignments,
 * obligations, target dates and history are kept, while new enrolment and new assignments are refused.
 */
@Service
public class CatalogueAdminService {

    public record CreateCourseRequest(
            @NotBlank @Size(max = 32) String courseCode,
            @NotBlank @Size(max = 500) String title,
            @Size(max = 4000) String description,
            @NotBlank @Size(max = 64) String category,
            @NotNull ProviderCode provider,
            @Size(max = 128) String providerContentId,
            @PositiveOrZero @JsonAlias("estimatedHours") BigDecimal durationHours,
            boolean paid,
            @PositiveOrZero @JsonAlias("costAmount") BigDecimal costEur,
            @NotBlank @Size(max = 2048) String externalUrl) {}

    /** Course code, provider and provider content id are identity keys used by imports and stay immutable. */
    public record UpdateCourseRequest(
            @NotBlank @Size(max = 500) String title,
            @Size(max = 4000) String description,
            @NotBlank @Size(max = 64) String category,
            @PositiveOrZero @JsonAlias("estimatedHours") BigDecimal durationHours,
            boolean paid,
            @PositiveOrZero @JsonAlias("costAmount") BigDecimal costEur,
            @NotBlank @Size(max = 2048) String externalUrl) {}

    private final CourseRepository courses;
    private final LearningProviderRepository providers;
    private final AuditTrail auditTrail;

    public CatalogueAdminService(
            CourseRepository courses, LearningProviderRepository providers, AuditTrail auditTrail) {
        this.courses = courses;
        this.providers = providers;
        this.auditTrail = auditTrail;
    }

    @Transactional
    public CourseDto create(CurrentUser user, CreateCourseRequest body) {
        requireTraining(user);
        String code = body.courseCode().strip().toUpperCase(Locale.ROOT);
        if (courses.findByCourseCode(code).isPresent()) {
            throw new DomainException(
                    "duplicate-course-code", HttpStatus.CONFLICT, "Course code already exists: " + code);
        }
        LearningProvider provider = providers
                .findByCode(body.provider())
                .orElseThrow(() -> new ResourceNotFoundException("Provider", body.provider()));
        String contentId = blank(body.providerContentId())
                ? code
                : body.providerContentId().strip();
        if (courses.findByProviderIdAndProviderContentId(provider.getId(), contentId)
                .isPresent()) {
            throw new DomainException(
                    "duplicate-provider-content",
                    HttpStatus.CONFLICT,
                    "Provider content id already exists for " + body.provider() + ": " + contentId);
        }
        Course c = new Course();
        c.setCourseCode(code);
        c.setProvider(provider);
        c.setProviderContentId(contentId);
        c.setActive(true);
        apply(
                c,
                body.title(),
                body.description(),
                body.category(),
                body.durationHours(),
                body.paid(),
                body.costEur(),
                body.externalUrl());
        c.setActive(true);
        c.setUrlProvenance(blank(body.externalUrl()) ? null : "Application catalogue maintenance");
        courses.saveAndFlush(c);
        audit(user, "COURSE_CREATED", c, null, state(c), "Course " + code + " created");
        return CourseDto.from(c);
    }

    @Transactional
    public CourseDto update(CurrentUser user, UUID id, UpdateCourseRequest body) {
        requireTraining(user);
        Course c = find(id);
        Map<String, Object> before = state(c);
        apply(
                c,
                body.title(),
                body.description(),
                body.category(),
                body.durationHours(),
                body.paid(),
                body.costEur(),
                body.externalUrl());
        courses.saveAndFlush(c);
        audit(user, "COURSE_UPDATED", c, before, state(c), "Course " + c.getCourseCode() + " updated");
        return CourseDto.from(c);
    }

    @Transactional
    public CourseDto setActive(CurrentUser user, UUID id, boolean active) {
        requireTraining(user);
        Course c = find(id);
        if (c.isActive() == active) {
            return CourseDto.from(c);
        }
        if (active && blank(c.getExternalUrl())) {
            throw new DomainException(
                    "external-url-required",
                    HttpStatus.CONFLICT,
                    "An active course needs an external URL; edit the course first");
        }
        Map<String, Object> before = state(c);
        c.setActive(active);
        courses.saveAndFlush(c);
        audit(
                user,
                active ? "COURSE_ACTIVATED" : "COURSE_DEACTIVATED",
                c,
                before,
                state(c),
                "Course " + c.getCourseCode() + (active ? " activated" : " deactivated (existing obligations kept)"));
        return CourseDto.from(c);
    }

    private void apply(
            Course c,
            String title,
            String description,
            String category,
            BigDecimal hours,
            boolean paid,
            BigDecimal cost,
            String url) {
        BigDecimal amount = cost == null ? BigDecimal.ZERO : cost.setScale(2, RoundingMode.HALF_UP);
        if (paid && amount.signum() <= 0) {
            throw new DomainException(
                    "cost-required", HttpStatus.BAD_REQUEST, "A paid course needs a cost greater than zero");
        }
        c.setTitle(title.strip());
        c.setDescription(blank(description) ? null : description.strip());
        c.setCategory(category.strip());
        c.setDurationHours(hours);
        c.setCostEur(paid ? amount : BigDecimal.ZERO.setScale(2));
        if (blank(url) && c.isActive()) {
            throw new DomainException(
                    "external-url-required", HttpStatus.BAD_REQUEST, "An active course needs an external URL");
        }
        c.setExternalUrl(blank(url) ? null : url.strip());
    }

    private Course find(UUID id) {
        return courses.findById(id).orElseThrow(() -> new ResourceNotFoundException("Course", id));
    }

    private void audit(
            CurrentUser user,
            String type,
            Course c,
            Map<String, Object> before,
            Map<String, Object> after,
            String msg) {
        auditTrail.record(new AuditRecord(
                type, "Course", c.getId().toString(), user.role().name(), before, after, null, null, msg));
    }

    private static Map<String, Object> state(Course c) {
        Map<String, Object> m = new HashMap<>();
        m.put("courseCode", c.getCourseCode());
        m.put("title", c.getTitle());
        m.put("description", c.getDescription());
        m.put("category", c.getCategory());
        m.put("provider", c.getProvider().getCode().name());
        m.put(
                "durationHours",
                c.getDurationHours() == null ? null : c.getDurationHours().toPlainString());
        m.put("costEur", c.getCostEur().toPlainString());
        m.put("active", c.isActive());
        m.put("externalUrl", c.getExternalUrl());
        return m;
    }

    private static void requireTraining(CurrentUser user) {
        if (user.role() != AppRole.TRAINING) {
            throw new DomainException("not-allowed", HttpStatus.FORBIDDEN, "Only Training maintains the catalogue");
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
