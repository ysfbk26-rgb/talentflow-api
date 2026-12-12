package com.talentflow_api.imports.handler;

import com.talentflow_api.catalogue.domain.ProviderCode;
import com.talentflow_api.imports.domain.ActivityOrigin;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Provider-neutral learning activity produced by a pure row mapper, then persisted by {@link LearningActivityWriter}.
 *
 * @param naturalKey idempotency key, unique per provider and origin
 * @param courseCode explicit catalogue CourseID when the source supplies it
 * @param catalogueContentId provider content identifier used to find the catalogue course otherwise
 */
public record ActivityData(
        ProviderCode provider,
        ActivityOrigin origin,
        String naturalKey,
        String email,
        String courseCode,
        String catalogueContentId,
        String providerContentId,
        String contentName,
        String contentType,
        BigDecimal progressPercent,
        String rawProgressValue,
        boolean completed,
        Instant completionAt,
        LocalDate activityDate,
        BigDecimal spentHours,
        BigDecimal estimatedDurationHours,
        LocalDate registrationStart,
        LocalDate registrationEnd,
        Instant firstCompletionAt,
        String successFlag,
        String groupingCode,
        String sessionName,
        String externalSubjectId,
        String requestCode) {}
