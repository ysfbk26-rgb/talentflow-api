package com.talentflow_api.skills.repository;

import com.talentflow_api.skills.domain.SkillCategory;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SkillCategoryRepository extends JpaRepository<SkillCategory, UUID> {

    List<SkillCategory> findAllByOrderByDisplayOrderAscNameAsc();
}
