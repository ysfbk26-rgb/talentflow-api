package com.talentflow_api.skills.dto;

import com.talentflow_api.skills.domain.Skill;
import java.util.UUID;

/** One catalog skill. */
public record SkillDto(UUID id, String name, UUID categoryId, boolean custom) {

    public static SkillDto from(Skill skill) {
        return new SkillDto(skill.getId(), skill.getName(), skill.getCategory().getId(), skill.isCustom());
    }
}
