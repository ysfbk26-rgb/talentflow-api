package com.talentflow_api.skills.dto;

import java.util.List;
import java.util.UUID;

/** One sidebar category with its skills, alphabetically. */
public record SkillCategoryDto(UUID id, String name, String slug, int displayOrder, List<SkillDto> skills) {}
