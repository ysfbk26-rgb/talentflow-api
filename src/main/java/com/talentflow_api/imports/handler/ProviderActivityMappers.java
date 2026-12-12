package com.talentflow_api.imports.handler;

import com.talentflow_api.catalogue.domain.ProviderCode;
import com.talentflow_api.common.text.Emails;
import com.talentflow_api.imports.domain.ActivityOrigin;
import com.talentflow_api.imports.parsing.CellValues;
import com.talentflow_api.imports.parsing.SourceRecord;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Pure row mappers implementing the provider normalization rules of FD section 2.1:
 * IFCAM completion from first-completion fields (not Success) and minutes / 60;
 * LinkedIn completion timestamp or 100% plus viewed hours; Pluralsight 0–1 fraction × 100 (raw 1 = complete) and
 * TotalHours (ContentDuration is only an estimate).
 */
public final class ProviderActivityMappers {

    public static final Set<String> IFCAM_HEADERS = Set.of(
            "ExternalId",
            "Email address",
            "Code",
            "Grouping code",
            "Formation",
            "Learning mode",
            "Session",
            "Start of registration",
            "End of registration",
            "Success",
            "Date de la première complétude",
            "Progression %",
            "1ère complétude",
            "Temps passé (min)",
            "Durée estimée (en minutes)",
            "Dernier accès");

    public static final Set<String> LINKEDIN_HEADERS = Set.of(
            "Email",
            "Unique User ID",
            "Content Name",
            "Content Type",
            "Content ID",
            "Hours Viewed (LinkedIn Learning and Organization Content Only)",
            "Percent Completed",
            "Started (PST/PDT)",
            "Last Viewed During Time Range (PST/PDT)",
            "Completed At (PST/PDT)");

    public static final Set<String> PLURALSIGHT_HEADERS = Set.of(
            "Email",
            "StartDate",
            "ContentType",
            "ContentId",
            "ContentName",
            "ContentDuration",
            "LastViewDate",
            "Year",
            "Month",
            "TotalHours",
            "CompletionPercentage");

    public static final Set<String> SUPPLEMENTARY_HEADERS = Set.of(
            "ActivityID",
            "EmployeeEmail",
            "Provider",
            "ProviderContentID",
            "CourseID",
            "ProgressPercent",
            "CompletionDate",
            "ActivityDate",
            "Hours",
            "Provenance",
            "RequestID");

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private ProviderActivityMappers() {}

    public static ActivityData ifcam(SourceRecord r) {
        String email = Emails.normalizeOrNull(r.get("Email address"));
        Instant firstCompletion = CellValues.utcInstant(r, "Date de la première complétude");
        LocalDate firstCompletionDate = CellValues.date(r, "1ère complétude");
        if (firstCompletion == null && firstCompletionDate != null) {
            firstCompletion = firstCompletionDate.atStartOfDay().toInstant(ZoneOffset.UTC);
        }
        boolean completed = firstCompletion != null;
        LocalDate activityDate = firstCompletion != null
                ? firstCompletion.atZone(ZoneOffset.UTC).toLocalDate()
                : firstNonNull(CellValues.date(r, "Dernier accès"), CellValues.date(r, "Start of registration"));
        String key = key(email, r.get("Code"), r.get("Session"), r.get("Start of registration"));
        return new ActivityData(
                ProviderCode.IFCAM,
                ActivityOrigin.PROVIDER_EXTRACT,
                key,
                email,
                null,
                r.get("Grouping code"),
                r.get("Code"),
                r.get("Formation"),
                r.get("Learning mode"),
                CellValues.percent(r, "Progression %"),
                r.get("Progression %"),
                completed,
                firstCompletion,
                activityDate,
                CellValues.minutesAsHours(r, "Temps passé (min)"),
                CellValues.minutesAsHours(r, "Durée estimée (en minutes)"),
                CellValues.date(r, "Start of registration"),
                CellValues.date(r, "End of registration"),
                firstCompletion,
                r.get("Success"),
                r.get("Grouping code"),
                r.get("Session"),
                r.get("ExternalId"),
                null);
    }

    public static ActivityData linkedIn(SourceRecord r) {
        String email = Emails.normalizeOrNull(r.get("Email"));
        BigDecimal progress = CellValues.percent(r, "Percent Completed");
        Instant completedAt = CellValues.linkedInInstant(r, "Completed At (PST/PDT)");
        Instant lastViewed = CellValues.linkedInInstant(r, "Last Viewed During Time Range (PST/PDT)");
        boolean completed = completedAt != null || (progress != null && progress.compareTo(HUNDRED) == 0);
        Instant activityInstant = firstNonNull(completedAt, lastViewed);
        String key = key(email, r.get("Content ID"), r.get("Started (PST/PDT)"));
        return new ActivityData(
                ProviderCode.LINKEDIN,
                ActivityOrigin.PROVIDER_EXTRACT,
                key,
                email,
                null,
                r.get("Content ID"),
                r.get("Content ID"),
                r.get("Content Name"),
                r.get("Content Type"),
                progress,
                r.get("Percent Completed"),
                completed,
                completedAt,
                activityInstant == null
                        ? null
                        : activityInstant.atZone(CellValues.LINKEDIN_ZONE).toLocalDate(),
                CellValues.durationAsHours(r, "Hours Viewed (LinkedIn Learning and Organization Content Only)"),
                null,
                startDate(r),
                null,
                completedAt,
                null,
                null,
                null,
                r.get("Unique User ID"),
                null);
    }

    public static ActivityData pluralsight(SourceRecord r) {
        String email = Emails.normalizeOrNull(r.get("Email"));
        BigDecimal fraction = CellValues.decimal(r, "CompletionPercentage");
        BigDecimal progress = fraction == null
                ? null
                : CellValues.requirePercentRange(
                        "CompletionPercentage", r.get("CompletionPercentage"), fraction.multiply(HUNDRED));
        boolean completed = fraction != null && fraction.compareTo(BigDecimal.ONE) == 0;
        String period = r.get("Year") + "-" + r.get("Month");
        String key = key(email, r.get("ContentId"), period);
        return new ActivityData(
                ProviderCode.PLURALSIGHT,
                ActivityOrigin.PROVIDER_EXTRACT,
                key,
                email,
                null,
                r.get("ContentId"),
                r.get("ContentId"),
                r.get("ContentName"),
                r.get("ContentType"),
                progress,
                r.get("CompletionPercentage"),
                completed,
                null,
                CellValues.date(r, "LastViewDate"),
                CellValues.scaled(CellValues.decimal(r, "TotalHours")),
                CellValues.scaled(CellValues.decimal(r, "ContentDuration")),
                CellValues.date(r, "StartDate"),
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    public static ActivityData supplementary(SourceRecord r, ProviderCode provider) {
        String email = Emails.normalizeOrNull(r.get("EmployeeEmail"));
        BigDecimal progress = CellValues.percent(r, "ProgressPercent");
        LocalDate completionDate = CellValues.date(r, "CompletionDate");
        boolean completed = completionDate != null || (progress != null && progress.compareTo(HUNDRED) == 0);
        return new ActivityData(
                provider,
                ActivityOrigin.SUPPLEMENTARY,
                r.require("ActivityID"),
                email,
                r.get("CourseID"),
                r.get("ProviderContentID"),
                r.get("ProviderContentID"),
                null,
                null,
                progress,
                r.get("ProgressPercent"),
                completed,
                completionDate == null ? null : completionDate.atStartOfDay().toInstant(ZoneOffset.UTC),
                firstNonNull(CellValues.date(r, "ActivityDate"), completionDate),
                CellValues.scaled(CellValues.decimal(r, "Hours")),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                r.get("RequestID"));
    }

    private static LocalDate startDate(SourceRecord r) {
        Instant started = CellValues.linkedInInstant(r, "Started (PST/PDT)");
        return started == null ? null : started.atZone(CellValues.LINKEDIN_ZONE).toLocalDate();
    }

    static String key(String... parts) {
        String joined = Stream.of(parts)
                .map(part -> Objects.requireNonNullElse(part, ""))
                .collect(Collectors.joining("|"));
        return joined.length() <= 512 ? joined : joined.substring(0, 512);
    }

    private static <T> T firstNonNull(T first, T second) {
        return first != null ? first : second;
    }
}
