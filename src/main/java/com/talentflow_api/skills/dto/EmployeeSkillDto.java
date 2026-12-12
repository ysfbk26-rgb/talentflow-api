package com.talentflow_api.skills.dto;

import com.talentflow_api.skills.domain.EmployeeSkill;
import com.talentflow_api.skills.domain.SkillProficiencyLevel;
import java.time.Instant;
import java.util.UUID;

/** A declared skill with its level. */
public record EmployeeSkillDto(
        UUID skillId,
        String skillName,
        UUID categoryId,
        String categoryName,
        SkillProficiencyLevel proficiencyLevel,
        Instant updatedAt) {

    public static EmployeeSkillDto from(EmployeeSkill employeeSkill) {
        return new EmployeeSkillDto(
                employeeSkill.getSkill().getId(),
                employeeSkill.getSkill().getName(),
                employeeSkill.getSkill().getCategory().getId(),
                employeeSkill.getSkill().getCategory().getName(),
                employeeSkill.getProficiencyLevel(),
                employeeSkill.getUpdatedAt());
    }
}
