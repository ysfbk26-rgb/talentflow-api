package com.talentflow_api.catalogue.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.talentflow_api.catalogue.domain.Course;
import com.talentflow_api.catalogue.domain.LearningPath;
import com.talentflow_api.catalogue.domain.LearningProvider;
import com.talentflow_api.catalogue.domain.ProviderCode;
import com.talentflow_api.catalogue.repository.CourseRepository;
import com.talentflow_api.catalogue.repository.LearningPathRepository;
import com.talentflow_api.catalogue.service.CatalogueQueryService.CourseFilter;
import com.talentflow_api.common.error.ResourceNotFoundException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

class CatalogueQueryServiceTest {

    private final CourseRepository courseRepository = mock(CourseRepository.class);
    private final LearningPathRepository pathRepository = mock(LearningPathRepository.class);
    private final CatalogueQueryService service = new CatalogueQueryService(courseRepository, pathRepository);

    private final UUID courseId = UUID.randomUUID();

    @Test
    void coursesMapsPageAndCourseLoadsOrFails() {
        Course course = sampleCourse();
        when(courseRepository.findAll(any(Specification.class), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(course)));

        var page = service.courses(
                new CourseFilter("sec", ProviderCode.LINKEDIN, "Security", true, false), PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().getFirst().courseCode()).isEqualTo("SEC-101");

        when(courseRepository.findById(courseId)).thenReturn(Optional.of(course));
        assertThat(service.course(courseId).title()).isEqualTo("Security basics");

        UUID missing = UUID.randomUUID();
        when(courseRepository.findById(missing)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.course(missing)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void learningPathsListsOrderedDtos() {
        LearningPath path = new LearningPath();
        path.setId(UUID.randomUUID());
        path.setPathCode("LP1");
        path.setName("Path one");
        when(pathRepository.findAllByOrderByPathCodeAsc()).thenReturn(List.of(path));

        assertThat(service.learningPaths()).hasSize(1).first().satisfies(dto -> {
            assertThat(dto.pathCode()).isEqualTo("LP1");
            assertThat(dto.mandatoryModuleCount()).isZero();
        });
    }

    private Course sampleCourse() {
        LearningProvider provider = new LearningProvider();
        provider.setId(UUID.randomUUID());
        provider.setCode(ProviderCode.LINKEDIN);
        provider.setName("LinkedIn Learning");
        Course course = new Course();
        course.setId(courseId);
        course.setCourseCode("SEC-101");
        course.setProvider(provider);
        course.setProviderContentId("c1");
        course.setTitle("Security basics");
        course.setCategory("Security");
        course.setCostEur(BigDecimal.ZERO.setScale(2));
        course.setActive(true);
        course.setExternalUrl("https://example.invalid");
        return course;
    }
}
