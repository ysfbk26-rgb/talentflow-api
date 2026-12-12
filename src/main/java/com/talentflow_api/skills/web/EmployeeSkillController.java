package com.talentflow_api.skills.web;

import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.skills.domain.SkillProficiencyLevel;
import com.talentflow_api.skills.dto.CreateCustomSkillRequest;
import com.talentflow_api.skills.dto.EmployeeSkillsResponse;
import com.talentflow_api.skills.dto.SkillCatalogResponse;
import com.talentflow_api.skills.dto.SkillDirectoryResponse;
import com.talentflow_api.skills.dto.SkillDto;
import com.talentflow_api.skills.dto.UpdateMySkillsRequest;
import com.talentflow_api.skills.service.EmployeeSkillService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** MySkills: catalog, own board (any role), per-employee view (role-scoped) and the skills directory. */
@RestController
@RequestMapping("/api/v1")
public class EmployeeSkillController {

    private final EmployeeSkillService service;
    private final CurrentUserProvider currentUserProvider;

    public EmployeeSkillController(EmployeeSkillService service, CurrentUserProvider currentUserProvider) {
        this.service = service;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/skills/catalog")
    SkillCatalogResponse catalog(@RequestParam(required = false) String q) {
        return service.getCatalog(q);
    }

    @PostMapping("/skills/custom")
    @ResponseStatus(HttpStatus.CREATED)
    SkillDto createCustom(@Valid @RequestBody CreateCustomSkillRequest body) {
        return service.createCustomSkill(body, currentUserProvider.require());
    }

    @GetMapping("/skills/directory")
    @PreAuthorize("hasAnyRole('MANAGER', 'TRAINING')")
    SkillDirectoryResponse directory(
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID skillId,
            @RequestParam(required = false) SkillProficiencyLevel level,
            @RequestParam(required = false) String q) {
        return service.getSkillsDirectory(categoryId, skillId, level, q, currentUserProvider.require());
    }

    @GetMapping("/me/skills")
    EmployeeSkillsResponse mySkills() {
        return service.getMySkills(currentUserProvider.require());
    }

    @PutMapping("/me/skills")
    EmployeeSkillsResponse replaceMySkills(@Valid @RequestBody UpdateMySkillsRequest body) {
        return service.replaceMySkills(body, currentUserProvider.require());
    }

    @PostMapping("/me/skills/review")
    EmployeeSkillsResponse markReviewed() {
        return service.markMyProfileReviewed(currentUserProvider.require());
    }

    @GetMapping("/employees/{employeeId}/skills")
    EmployeeSkillsResponse employeeSkills(@PathVariable UUID employeeId) {
        return service.getEmployeeSkills(employeeId, currentUserProvider.require());
    }
}
