package com.talentflow_api.organization.web;

import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.common.web.PageRequests;
import com.talentflow_api.common.web.PageResponse;
import com.talentflow_api.organization.service.EmployeeDtos.BusinessUnitRef;
import com.talentflow_api.organization.service.EmployeeDtos.EmployeeDetail;
import com.talentflow_api.organization.service.EmployeeDtos.EmployeeSummary;
import com.talentflow_api.organization.service.EmployeeQueryService;
import com.talentflow_api.organization.service.EmployeeQueryService.EmployeeFilter;
import com.talentflow_api.organization.service.EmployeeQueryService.StatusFilter;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Employee directory, scoped by the session role (TRAINING/FINANCE all, MANAGER team, EMPLOYEE self). */
@RestController
@RequestMapping("/api/v1")
public class EmployeeController {

    private final EmployeeQueryService queryService;
    private final CurrentUserProvider currentUserProvider;

    public EmployeeController(EmployeeQueryService queryService, CurrentUserProvider currentUserProvider) {
        this.queryService = queryService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/employees")
    PageResponse<EmployeeSummary> employees(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String email,
            @RequestParam(required = false) UUID businessUnitId,
            @RequestParam(required = false) StatusFilter status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return PageResponse.from(queryService.search(
                currentUserProvider.require(),
                new EmployeeFilter(search, email, businessUnitId, status),
                PageRequests.of(page, size, Sort.by("fullName"))));
    }

    @GetMapping("/employees/{id}")
    EmployeeDetail employee(@PathVariable UUID id) {
        return queryService.get(currentUserProvider.require(), id);
    }

    @GetMapping("/business-units")
    List<BusinessUnitRef> businessUnits() {
        return queryService.businessUnits();
    }
}
