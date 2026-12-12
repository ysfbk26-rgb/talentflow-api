package com.talentflow_api.catalogue.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.talentflow_api.catalogue.repository.CourseRepository;
import com.talentflow_api.common.error.ResourceNotFoundException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CourseImpactServiceTest {

    private final CourseRepository courses = mock(CourseRepository.class);
    private final EntityManager em = mock(EntityManager.class);
    private final CourseImpactService service = new CourseImpactService(courses, em);

    private final UUID courseId = UUID.randomUUID();

    @Test
    void impactAggregatesCountsWhenCourseExists() {
        when(courses.existsById(courseId)).thenReturn(true);
        TypedQuery<Long> query = longQuery();
        when(em.createQuery(anyString(), eq(Long.class))).thenReturn(query);
        when(query.getSingleResult()).thenReturn(4L, 2L, 1L, 3L);

        CourseImpactService.CourseImpactDto dto = service.impact(courseId);

        assertThat(dto.courseId()).isEqualTo(courseId);
        assertThat(dto.assignedEmployees()).isEqualTo(4);
        assertThat(dto.openObligations()).isEqualTo(2);
        assertThat(dto.pendingRequests()).isEqualTo(1);
        assertThat(dto.learningPaths()).isEqualTo(3);
    }

    @Test
    void impactFailsWhenCourseMissing() {
        when(courses.existsById(courseId)).thenReturn(false);
        assertThatThrownBy(() -> service.impact(courseId)).isInstanceOf(ResourceNotFoundException.class);
    }

    @SuppressWarnings("unchecked")
    private TypedQuery<Long> longQuery() {
        TypedQuery<Long> query = mock(TypedQuery.class);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        return query;
    }
}
