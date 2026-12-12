package com.talentflow_api.ifcam.repository;

import com.talentflow_api.ifcam.domain.PiforCourseMapping;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PiforCourseMappingRepository extends JpaRepository<PiforCourseMapping, UUID> {
    List<PiforCourseMapping> findByPiforCodeId(UUID piforCodeId);

    List<PiforCourseMapping> findByCourseCode(String courseCode);
}
