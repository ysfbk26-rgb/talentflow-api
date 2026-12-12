package com.talentflow_api.catalogue.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.catalogue.domain.Course;
import com.talentflow_api.catalogue.domain.LearningProvider;
import com.talentflow_api.catalogue.domain.ProviderCode;
import com.talentflow_api.catalogue.repository.CourseRepository;
import com.talentflow_api.catalogue.repository.LearningProviderRepository;
import com.talentflow_api.catalogue.service.CatalogueAdminService.CreateCourseRequest;
import com.talentflow_api.catalogue.service.CatalogueAdminService.UpdateCourseRequest;
import com.talentflow_api.catalogue.service.CatalogueDtos.CourseDto;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CatalogueAdminServiceTest {

    private final CourseRepository courses = mock(CourseRepository.class);
    private final LearningProviderRepository providers = mock(LearningProviderRepository.class);
    private final AuditTrail auditTrail = mock(AuditTrail.class);
    private final CatalogueAdminService service = new CatalogueAdminService(courses, providers, auditTrail);

    private final UUID courseId = UUID.randomUUID();
    private final UUID providerId = UUID.randomUUID();
    private final LearningProvider provider = provider();
    private final CurrentUser training = user(AppRole.TRAINING);

    @BeforeEach
    void persistAssignsId() {
        when(courses.saveAndFlush(any(Course.class))).thenAnswer(invocation -> {
            Course saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(courseId);
            }
            return saved;
        });
    }

    @Test
    void createPersistsActiveCourseAndAudits() {
        when(courses.findByCourseCode("SEC-101")).thenReturn(Optional.empty());
        when(providers.findByCode(ProviderCode.LINKEDIN)).thenReturn(Optional.of(provider));
        when(courses.findByProviderIdAndProviderContentId(providerId, "content-1"))
                .thenReturn(Optional.empty());

        CreateCourseRequest body = new CreateCourseRequest(
                "sec-101",
                "Security basics",
                "Intro",
                "Security",
                ProviderCode.LINKEDIN,
                "content-1",
                BigDecimal.ONE,
                false,
                BigDecimal.ZERO,
                "https://example.invalid/course");

        CourseDto dto = service.create(training, body);

        assertThat(dto.courseCode()).isEqualTo("SEC-101");
        assertThat(dto.active()).isTrue();
        assertThat(dto.externalUrl()).isEqualTo("https://example.invalid/course");
        verify(auditTrail).record(any());
    }

    @Test
    void createRejectsDuplicateCodeProviderContentAndNonTrainingRole() {
        when(courses.findByCourseCode("DUP")).thenReturn(Optional.of(course()));
        assertThatThrownBy(() -> service.create(
                        training,
                        new CreateCourseRequest(
                                "dup",
                                "T",
                                null,
                                "C",
                                ProviderCode.LINKEDIN,
                                "x",
                                null,
                                false,
                                null,
                                "https://example.invalid")))
                .isInstanceOf(DomainException.class);

        when(courses.findByCourseCode("NEW")).thenReturn(Optional.empty());
        when(providers.findByCode(ProviderCode.LINKEDIN)).thenReturn(Optional.of(provider));
        when(courses.findByProviderIdAndProviderContentId(providerId, "taken")).thenReturn(Optional.of(course()));
        assertThatThrownBy(() -> service.create(
                        training,
                        new CreateCourseRequest(
                                "new",
                                "T",
                                null,
                                "C",
                                ProviderCode.LINKEDIN,
                                "taken",
                                null,
                                false,
                                null,
                                "https://example.invalid")))
                .isInstanceOf(DomainException.class);

        when(providers.findByCode(ProviderCode.PLURALSIGHT)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.create(
                        training,
                        new CreateCourseRequest(
                                "x",
                                "T",
                                null,
                                "C",
                                ProviderCode.PLURALSIGHT,
                                null,
                                null,
                                false,
                                null,
                                "https://example.invalid")))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThatThrownBy(() -> service.create(user(AppRole.MANAGER), createBody()))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void updateAndSetActiveHandleHappyPathAndGuards() {
        Course existing = course();
        existing.setExternalUrl("https://example.invalid/old");
        when(courses.findById(courseId)).thenReturn(Optional.of(existing));

        UpdateCourseRequest update = new UpdateCourseRequest(
                "Updated title",
                "desc",
                "Cat",
                BigDecimal.TEN,
                true,
                new BigDecimal("12.50"),
                "https://example.invalid/new");
        assertThat(service.update(training, courseId, update).title()).isEqualTo("Updated title");

        assertThatThrownBy(() -> service.update(user(AppRole.FINANCE), courseId, update))
                .isInstanceOf(DomainException.class);

        Course inactive = course();
        inactive.setActive(false);
        inactive.setExternalUrl(null);
        when(courses.findById(courseId)).thenReturn(Optional.of(inactive));
        assertThatThrownBy(() -> service.setActive(training, courseId, true)).isInstanceOf(DomainException.class);

        inactive.setExternalUrl("https://example.invalid/back");
        assertThat(service.setActive(training, courseId, true).active()).isTrue();

        Course active = course();
        when(courses.findById(courseId)).thenReturn(Optional.of(active));
        assertThat(service.setActive(training, courseId, true).active()).isTrue();
    }

    @Test
    void applyRejectsPaidCourseWithoutPositiveCost() {
        when(providers.findByCode(ProviderCode.LINKEDIN)).thenReturn(Optional.of(provider));
        when(courses.findByCourseCode(any())).thenReturn(Optional.empty());
        when(courses.findByProviderIdAndProviderContentId(any(), any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(
                        training,
                        new CreateCourseRequest(
                                "paid",
                                "Paid",
                                null,
                                "Cat",
                                ProviderCode.LINKEDIN,
                                "p1",
                                null,
                                true,
                                BigDecimal.ZERO,
                                "https://example.invalid")))
                .isInstanceOf(DomainException.class);

        when(courses.findById(courseId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.update(
                        training,
                        courseId,
                        new UpdateCourseRequest("T", null, "C", null, true, null, "https://example.invalid")))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private static CreateCourseRequest createBody() {
        return new CreateCourseRequest(
                "c1", "Title", null, "Cat", ProviderCode.LINKEDIN, "pc", null, false, null, "https://example.invalid");
    }

    private Course course() {
        Course c = new Course();
        c.setId(courseId);
        c.setCourseCode("SEC-101");
        c.setProvider(provider);
        c.setProviderContentId("content-1");
        c.setTitle("Security basics");
        c.setCategory("Security");
        c.setCostEur(BigDecimal.ZERO.setScale(2));
        c.setActive(true);
        c.setExternalUrl("https://example.invalid/course");
        return c;
    }

    private LearningProvider provider() {
        LearningProvider p = new LearningProvider();
        p.setId(providerId);
        p.setCode(ProviderCode.LINKEDIN);
        p.setName("LinkedIn Learning");
        return p;
    }

    private static CurrentUser user(AppRole role) {
        return new CurrentUser() {
            @Override
            public UUID id() {
                return UUID.randomUUID();
            }

            @Override
            public String email() {
                return "trainer@example.invalid";
            }

            @Override
            public AppRole role() {
                return role;
            }
        };
    }
}
