package com.talentflow_api.skills.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** POST /api/v1/skills/custom: adds a skill to a category, or returns the existing one with the same name. */
public record CreateCustomSkillRequest(
        @NotNull UUID categoryId, @NotBlank @Size(max = 100) String name) {}
