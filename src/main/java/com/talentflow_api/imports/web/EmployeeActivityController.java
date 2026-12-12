package com.talentflow_api.imports.web;

import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.common.web.PageRequests;
import com.talentflow_api.common.web.PageResponse;
import com.talentflow_api.imports.service.EmployeeActivityDtos.ActivityStatus;
import com.talentflow_api.imports.service.EmployeeActivityDtos.EmployeeActivityDto;
import com.talentflow_api.imports.service.EmployeeActivityQueryService;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** An employee's normalized learning history, scoped exactly like the employee profile. */
@RestController
@RequestMapping("/api/v1/employees/{id}/activities")
public class EmployeeActivityController {

    private final EmployeeActivityQueryService queryService;
    private final CurrentUserProvider currentUserProvider;

    public EmployeeActivityController(
            EmployeeActivityQueryService queryService, CurrentUserProvider currentUserProvider) {
        this.queryService = queryService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    PageResponse<EmployeeActivityDto> activities(
            @PathVariable UUID id,
            @RequestParam(required = false) ActivityStatus status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return PageResponse.from(
                queryService.list(currentUserProvider.require(), id, status, PageRequests.of(page, size, null)));
    }
}
