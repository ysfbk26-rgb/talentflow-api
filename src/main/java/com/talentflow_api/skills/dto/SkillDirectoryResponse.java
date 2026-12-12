package com.talentflow_api.skills.dto;

import java.util.List;

/** GET /api/v1/skills/directory. scope is TEAM for managers and ALL for the training profile. */
public record SkillDirectoryResponse(String scope, int totalEmployees, List<SkillDirectoryEntryDto> employees) {}
