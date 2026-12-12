package com.talentflow_api.catalogue.repository;

import com.talentflow_api.catalogue.domain.Course;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface CourseRepository extends JpaRepository<Course, UUID>, JpaSpecificationExecutor<Course> {
    Optional<Course> findByCourseCode(String courseCode);

    Optional<Course> findByProviderIdAndProviderContentId(UUID providerId, String providerContentId);
}
