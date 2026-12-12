package com.talentflow_api.skills.dto;

import java.util.List;

/** GET /api/v1/skills/catalog: categories by display order, each with its matching skills. */
public record SkillCatalogResponse(List<SkillCategoryDto> categories) {}
