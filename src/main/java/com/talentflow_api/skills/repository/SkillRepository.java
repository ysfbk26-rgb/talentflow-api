package com.talentflow_api.skills.repository;

import com.talentflow_api.skills.domain.Skill;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SkillRepository extends JpaRepository<Skill, UUID> {

    Optional<Skill> findByNormalizedName(String normalizedName);

    @Query("select s from Skill s join fetch s.category order by s.name")
    List<Skill> findAllWithCategory();
}
