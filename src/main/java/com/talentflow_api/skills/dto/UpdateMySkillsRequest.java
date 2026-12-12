package com.talentflow_api.skills.dto;

import com.talentflow_api.skills.domain.SkillProficiencyLevel;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** PUT /api/v1/me/skills: the full board. Skills left out are removed. */
public record UpdateMySkillsRequest(
        @NotNull @Size(max = 500) List<@Valid @NotNull SkillAssignment> skills) {

    public record SkillAssignment(
            @NotNull UUID skillId, @NotNull SkillProficiencyLevel proficiencyLevel) {}
}
