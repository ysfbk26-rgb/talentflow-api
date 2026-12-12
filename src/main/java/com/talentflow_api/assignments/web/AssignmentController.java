package com.talentflow_api.assignments.web;

import com.talentflow_api.assignments.service.AssignmentDtos.AcceptAllResult;
import com.talentflow_api.assignments.service.AssignmentDtos.AssignmentDto;
import com.talentflow_api.assignments.service.AssignmentDtos.AssignmentFilter;
import com.talentflow_api.assignments.service.AssignmentDtos.BulkAssignRequest;
import com.talentflow_api.assignments.service.AssignmentDtos.BulkAssignResult;
import com.talentflow_api.assignments.service.AssignmentDtos.CreateAssignmentRequest;
import com.talentflow_api.assignments.service.AssignmentService;
import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.common.web.PageRequests;
import com.talentflow_api.common.web.PageResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Mandatory assignments, recommendations and acceptance (AT01 / AT06), role-scoped. */
@RestController
@RequestMapping("/api/v1/assignments")
public class AssignmentController {

    private final AssignmentService service;
    private final CurrentUserProvider currentUserProvider;

    public AssignmentController(AssignmentService service, CurrentUserProvider currentUserProvider) {
        this.service = service;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('EMPLOYEE', 'MANAGER', 'TRAINING')")
    PageResponse<AssignmentDto> list(
            @RequestParam(required = false) UUID employeeId,
            @RequestParam(required = false) UUID courseId,
            @RequestParam(required = false) String assignmentType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Pageable p = PageRequests.of(page, size, null);
        return service.list(
                currentUserProvider.require(),
                new AssignmentFilter(employeeId, courseId, assignmentType, status, search),
                p.getPageNumber(),
                p.getPageSize());
    }

    @PostMapping("/bulk")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('TRAINING')")
    BulkAssignResult bulk(@Valid @RequestBody BulkAssignRequest body) {
        return service.bulkAssign(currentUserProvider.require(), body);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('MANAGER', 'TRAINING')")
    AssignmentDto create(@Valid @RequestBody CreateAssignmentRequest body) {
        return service.create(currentUserProvider.require(), body);
    }

    @PostMapping("/{id}/accept")
    @PreAuthorize("hasRole('EMPLOYEE')")
    AssignmentDto accept(@PathVariable UUID id) {
        return service.accept(currentUserProvider.require(), id);
    }

    @PostMapping("/accept-all")
    @PreAuthorize("hasRole('EMPLOYEE')")
    AcceptAllResult acceptAll() {
        return service.acceptAll(currentUserProvider.require());
    }
}
