package com.talentflow_api.skills.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** One employee of the skills directory with the skills matching the filters. */
public record SkillDirectoryEntryDto(
        UUID employeeId,
        String fullName,
        String jobTitle,
        String businessUnit,
        Instant skillsReviewedAt,
        List<EmployeeSkillDto> skills) {}
