package com.talentflow_api.imports.handler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.catalogue.domain.LearningProvider;
import com.talentflow_api.catalogue.domain.ProviderCode;
import com.talentflow_api.catalogue.repository.CourseRepository;
import com.talentflow_api.catalogue.repository.LearningProviderRepository;
import com.talentflow_api.imports.domain.ActivityOrigin;
import com.talentflow_api.imports.domain.ImportBatch;
import com.talentflow_api.imports.domain.ImportDisposition;
import com.talentflow_api.imports.domain.LearningActivity;
import com.talentflow_api.imports.repository.LearningActivityRepository;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.RowOutcome;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import com.talentflow_api.organization.service.IdentityMatch;
import com.talentflow_api.requests.repository.TrainingRequestRepository;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LearningActivityWriterTest {

    private final LearningActivityRepository activities = mock(LearningActivityRepository.class);
    private final LearningProviderRepository providers = mock(LearningProviderRepository.class);
    private final CourseRepository courses = mock(CourseRepository.class);
    private final EmployeeIdentityResolver resolver = mock(EmployeeIdentityResolver.class);
    private final LearningActivityWriter writer = new LearningActivityWriter(
            activities, mock(TrainingRequestRepository.class), new ReferenceLookups(providers, courses, resolver));
    private final LearningProvider ifcam = new LearningProvider();
    private final AtomicReference<LearningActivity> stored = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        ifcam.setId(UUID.randomUUID());
        ifcam.setCode(ProviderCode.IFCAM);
        when(providers.findByCode(ProviderCode.IFCAM)).thenReturn(Optional.of(ifcam));
        when(courses.findByProviderIdAndProviderContentId(any(), any())).thenReturn(Optional.empty());
        when(activities.save(any())).thenAnswer(invocation -> {
            LearningActivity activity = invocation.getArgument(0);
            if (activity.getId() == null) {
                activity.setId(UUID.randomUUID());
            }
            stored.set(activity);
            return activity;
        });
        when(activities.findByProviderIdAndActivityOriginAndSourceNaturalKey(any(), any(), any()))
                .thenAnswer(invocation -> Optional.ofNullable(stored.get()));
    }

    private static ImportContext context() {
        ImportBatch batch = new ImportBatch();
        batch.setFileName("20261118_Extract_IFCAM - Copia.csv");
        return new ImportContext(batch);
    }

    private static ActivityData activity(String email) {
        return new ActivityData(
                ProviderCode.IFCAM,
                ActivityOrigin.PROVIDER_EXTRACT,
                email + "|FOR-1|S|01/01/2026",
                email,
                null,
                "FOR-1",
                "FOR-1-EN",
                "Course",
                "Online training",
                BigDecimal.valueOf(100),
                "100.0",
                true,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "FOR-1",
                "S",
                "H1",
                null);
    }

    @Test
    void unmatchedEmailIsKeptUnresolvedAndReportedAsUnmatched() {
        when(resolver.resolve("orphan@example.invalid"))
                .thenReturn(new IdentityMatch.Unmatched("orphan@example.invalid"));

        RowOutcome outcome = writer.write(activity("orphan@example.invalid"), 2, context());

        assertThat(outcome.disposition()).isEqualTo(ImportDisposition.UNMATCHED);
        assertThat(outcome.code()).isEqualTo(ImportDiagnosticCode.UNMATCHED_EMAIL);
        assertThat(stored.get().getEmployee()).isNull();
        assertThat(stored.get().getUnresolvedEmail()).isEqualTo("orphan@example.invalid");
    }

    @Test
    void reimportingTheSameRowCreatesNoDuplicate() {
        Employee employee = new Employee();
        employee.setId(UUID.randomUUID());
        when(resolver.resolve("a@example.invalid")).thenReturn(new IdentityMatch.Matched(employee));

        RowOutcome first = writer.write(activity("a@example.invalid"), 2, context());
        RowOutcome second = writer.write(activity("a@example.invalid"), 2, context());

        assertThat(first.disposition()).isEqualTo(ImportDisposition.IMPORTED);
        assertThat(first.code()).isEqualTo(ImportDiagnosticCode.COURSE_NOT_IN_CATALOGUE);
        assertThat(second.disposition()).isEqualTo(ImportDisposition.DUPLICATE);
        assertThat(second.code()).isEqualTo(ImportDiagnosticCode.DUPLICATE_SKIPPED);
        verify(activities, times(1)).save(any());
    }

    @Test
    void sameKeyTwiceInOneFileIsADuplicateInFile() {
        Employee employee = new Employee();
        employee.setId(UUID.randomUUID());
        when(resolver.resolve("a@example.invalid")).thenReturn(new IdentityMatch.Matched(employee));
        ImportContext context = context();

        writer.write(activity("a@example.invalid"), 2, context);
        RowOutcome repeated = writer.write(activity("a@example.invalid"), 3, context);

        assertThat(repeated.code()).isEqualTo(ImportDiagnosticCode.DUPLICATE_IN_FILE);
        verify(activities, never()).delete(any());
    }
}
