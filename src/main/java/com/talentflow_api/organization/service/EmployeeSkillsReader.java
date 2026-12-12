package com.talentflow_api.organization.service;

import com.talentflow_api.organization.service.EmployeeDtos.SkillRef;
import java.util.List;
import java.util.UUID;

/** Port for the self-declared skills shown on Employee 360, implemented by the skills module. */
@FunctionalInterface
public interface EmployeeSkillsReader {

    List<SkillRef> skillsOf(UUID employeeId);
}
