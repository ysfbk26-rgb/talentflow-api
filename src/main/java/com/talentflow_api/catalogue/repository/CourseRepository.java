package com.talentflow_api.catalogue.repository;

import com.talentflow_api.catalogue.domain.Course;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CourseRepository extends JpaRepository<Course, UUID> {
    Optional<Course> findByCourseCode(String courseCode);

    Optional<Course> findByProviderIdAndProviderContentId(UUID providerId, String providerContentId);
}
