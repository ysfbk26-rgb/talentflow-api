package com.talentflow_api.requests.web;

import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.requests.service.ApproverConfigService;
import com.talentflow_api.requests.service.RequestDtos.ApproverDto;
import com.talentflow_api.requests.service.RequestDtos.ApproverRoleDto;
import com.talentflow_api.requests.service.RequestDtos.ApproverUpdate;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/approvers")
public class ApproverController {

    private final ApproverConfigService service;
    private final CurrentUserProvider currentUserProvider;

    public ApproverController(ApproverConfigService service, CurrentUserProvider currentUserProvider) {
        this.service = service;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('MANAGER', 'TRAINING', 'FINANCE')")
    List<ApproverRoleDto> list() {
        return service.list();
    }

    @GetMapping("/candidates")
    @PreAuthorize("hasRole('TRAINING')")
    List<ApproverDto> candidates(@RequestParam AppRole role) {
        return service.candidates(role);
    }

    @PutMapping("/{role}")
    @PreAuthorize("hasRole('TRAINING')")
    List<ApproverRoleDto> update(@PathVariable AppRole role, @Valid @RequestBody ApproverUpdate body) {
        return service.update(role, body, currentUserProvider.require().role().name());
    }
}
