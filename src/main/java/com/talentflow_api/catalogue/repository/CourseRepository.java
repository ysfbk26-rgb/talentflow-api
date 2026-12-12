package com.talentflow_api.catalogue.repository;

import com.talentflow_api.catalogue.domain.Course;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface CourseRepository extends JpaRepository<Course, UUID>, JpaSpecificationExecutor<Course> {
    @Query("select c from Course c join fetch c.provider")
    List<Course> findAllWithProvider();

    Optional<Course> findByCourseCode(String courseCode);

    Optional<Course> findByProviderIdAndProviderContentId(UUID providerId, String providerContentId);
}
