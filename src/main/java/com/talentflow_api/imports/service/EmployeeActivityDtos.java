package com.talentflow_api.imports.service;

import com.talentflow_api.imports.domain.ActivityOrigin;
import com.talentflow_api.imports.domain.LearningActivity;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

/** Read models for an employee's normalized learning history. */
public final class EmployeeActivityDtos {

    private EmployeeActivityDtos() {}

    /** Derived from the normalized activity: completed, started (progress or time spent) or not started. */
    public enum ActivityStatus {
        COMPLETED,
        IN_PROGRESS,
        NOT_STARTED
    }

    public record EmployeeActivityDto(
            UUID id,
            UUID courseId,
            String courseCode,
            String courseTitle,
            String courseCategory,
            String contentType,
            ActivityStatus status,
            LocalDate completionDate,
            LocalDate startDate,
            BigDecimal progressPercent,
            BigDecimal hours,
            BigDecimal estimatedHours,
            String successFlag,
            String provider,
            ActivityOrigin sourceSystem) {

        public static EmployeeActivityDto from(LearningActivity a) {
            var course = a.getCourse();
            String title = course != null ? course.getTitle() : a.getContentName();
            if (title == null || title.isBlank()) {
                title = a.getContentName();
            }
            return new EmployeeActivityDto(
                    a.getId(),
                    course == null ? null : course.getId(),
                    course == null ? null : course.getCourseCode(),
                    title,
                    course == null ? null : course.getCategory(),
                    a.getContentType(),
                    statusOf(a),
                    a.getCompletionAt() == null
                            ? null
                            : a.getCompletionAt().atZone(ZoneOffset.UTC).toLocalDate(),
                    a.getRegistrationStart(),
                    a.getProgressPercent(),
                    a.getSpentHours(),
                    a.getEstimatedDurationHours(),
                    a.getSuccessFlag(),
                    a.getProvider() == null ? null : a.getProvider().getName(),
                    a.getActivityOrigin());
        }

        static ActivityStatus statusOf(LearningActivity a) {
            if (a.isCompleted()) {
                return ActivityStatus.COMPLETED;
            }
            boolean started = positive(a.getProgressPercent()) || positive(a.getSpentHours());
            return started ? ActivityStatus.IN_PROGRESS : ActivityStatus.NOT_STARTED;
        }

        private static boolean positive(BigDecimal value) {
            return value != null && value.signum() > 0;
        }
    }
}
