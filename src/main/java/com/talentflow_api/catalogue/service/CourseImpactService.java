package com.talentflow_api.catalogue.service;

import com.talentflow_api.catalogue.repository.CourseRepository;
import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.compliance.domain.TrainingStatus;
import com.talentflow_api.requests.domain.RequestState;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only "what happens if I deactivate this course?" figures for the catalogue confirm dialog (AT10).
 * Deactivation keeps all of these; the numbers only tell the Training user what stays in flight.
 */
@Service
public class CourseImpactService {

    /** Counts that stay in place when a course is deactivated. */
    public record CourseImpactDto(
            UUID courseId, long assignedEmployees, long openObligations, long pendingRequests, long learningPaths) {}

    private final CourseRepository courses;
    private final EntityManager em;

    public CourseImpactService(CourseRepository courses, EntityManager em) {
        this.courses = courses;
        this.em = em;
    }

    @Transactional(readOnly = true)
    public CourseImpactDto impact(UUID courseId) {
        if (!courses.existsById(courseId)) {
            throw new ResourceNotFoundException("Course", courseId);
        }
        long assigned = count(
                "select count(distinct a.employee.id) from TrainingAssignment a where a.course.id = :id", courseId);
        long obligations = em.createQuery(
                        "select count(o) from Obligation o where o.course.id = :id"
                                + " and (o.trainingStatus is null or o.trainingStatus <> :done)",
                        Long.class)
                .setParameter("id", courseId)
                .setParameter("done", TrainingStatus.COMPLETED)
                .getSingleResult();
        long pending = em.createQuery(
                        "select count(r) from TrainingRequest r where r.course.id = :id and r.state = :pending",
                        Long.class)
                .setParameter("id", courseId)
                .setParameter("pending", RequestState.PENDING)
                .getSingleResult();
        long paths = count(
                "select count(distinct m.learningPath.id) from LearningPathModule m where m.course.id = :id", courseId);
        return new CourseImpactDto(courseId, assigned, obligations, pending, paths);
    }

    private long count(String jpql, UUID courseId) {
        return em.createQuery(jpql, Long.class).setParameter("id", courseId).getSingleResult();
    }
}
