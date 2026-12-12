package com.talentflow_api.skills.service;

import com.talentflow_api.organization.service.EmployeeDtos.SkillRef;
import com.talentflow_api.organization.service.EmployeeSkillsReader;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Feeds the declared skills into the Employee 360 payload without a dependency from organization to skills. */
@Component
public class JpaEmployeeSkillsReader implements EmployeeSkillsReader {

    private final EmployeeSkillService service;

    public JpaEmployeeSkillsReader(EmployeeSkillService service) {
        this.service = service;
    }

    @Override
    public List<SkillRef> skillsOf(UUID employeeId) {
        return service.skillsOf(employeeId).stream()
                .map(s -> new SkillRef(
                        s.skillId(),
                        s.skillName(),
                        s.categoryId(),
                        s.categoryName(),
                        s.proficiencyLevel().name()))
                .toList();
    }
}
