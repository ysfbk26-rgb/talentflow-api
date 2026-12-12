package com.talentflow_api.skills.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The skills board of one employee. skillsReviewedAt is null until the profile is marked as reviewed. */
public record EmployeeSkillsResponse(
        UUID employeeId, String employeeName, Instant skillsReviewedAt, List<EmployeeSkillDto> skills) {}
