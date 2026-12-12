package com.talentflow_api.imports.repository;

import com.talentflow_api.imports.domain.ActivityOrigin;
import com.talentflow_api.imports.domain.LearningActivity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LearningActivityRepository extends JpaRepository<LearningActivity, UUID> {
    Optional<LearningActivity> findByProviderIdAndActivityOriginAndSourceNaturalKey(
            UUID providerId, ActivityOrigin activityOrigin, String sourceNaturalKey);

    /** One query for a whole provider extract, with the associations an import compares. */
    @EntityGraph(attributePaths = {"employee", "course", "request"})
    List<LearningActivity> findByProviderIdAndActivityOrigin(UUID providerId, ActivityOrigin activityOrigin);

    /**
     * One employee's activities, newest completion first. {@code status} is ALL, COMPLETED, IN_PROGRESS or NOT_STARTED
     * (started means progress or time spent is above zero).
     */
    @Query(value = """
                    select a from LearningActivity a
                    left join fetch a.course c
                    left join fetch a.provider p
                    where a.employee.id = :employeeId
                      and (:status = 'ALL'
                        or (:status = 'COMPLETED' and a.completed = true)
                        or (:status = 'IN_PROGRESS' and a.completed = false
                            and (coalesce(a.progressPercent, 0) > 0 or coalesce(a.spentHours, 0) > 0))
                        or (:status = 'NOT_STARTED' and a.completed = false
                            and coalesce(a.progressPercent, 0) = 0 and coalesce(a.spentHours, 0) = 0))
                    order by a.completionAt desc nulls last, a.activityDate desc nulls last,
                             a.updatedAt desc nulls last, a.id
                    """, countQuery = """
                    select count(a) from LearningActivity a
                    where a.employee.id = :employeeId
                      and (:status = 'ALL'
                        or (:status = 'COMPLETED' and a.completed = true)
                        or (:status = 'IN_PROGRESS' and a.completed = false
                            and (coalesce(a.progressPercent, 0) > 0 or coalesce(a.spentHours, 0) > 0))
                        or (:status = 'NOT_STARTED' and a.completed = false
                            and coalesce(a.progressPercent, 0) = 0 and coalesce(a.spentHours, 0) = 0))
                    """)
    Page<LearningActivity> findForEmployee(
            @Param("employeeId") UUID employeeId, @Param("status") String status, Pageable pageable);
}
