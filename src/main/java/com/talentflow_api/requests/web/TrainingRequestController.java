package com.talentflow_api.requests.web;

import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.common.web.PageRequests;
import com.talentflow_api.common.web.PageResponse;
import com.talentflow_api.requests.service.RequestDtos.DecisionRequest;
import com.talentflow_api.requests.service.RequestDtos.RequestDto;
import com.talentflow_api.requests.service.RequestDtos.RequestFilter;
import com.talentflow_api.requests.service.RequestDtos.SubmitRequest;
import com.talentflow_api.requests.service.TrainingRequestService;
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

@RestController
@RequestMapping("/api/v1/requests")
public class TrainingRequestController {

    private final TrainingRequestService service;
    private final CurrentUserProvider currentUserProvider;

    public TrainingRequestController(TrainingRequestService service, CurrentUserProvider currentUserProvider) {
        this.service = service;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    PageResponse<RequestDto> list(
            @RequestParam(required = false) String state,
            @RequestParam(required = false) Boolean pendingMyApproval,
            @RequestParam(required = false) Boolean paid,
            @RequestParam(required = false) UUID businessUnitId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UUID employeeId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Pageable p = PageRequests.of(page, size, null);
        return service.list(
                currentUserProvider.require(),
                new RequestFilter(state, pendingMyApproval, paid, businessUnitId, search, employeeId),
                p.getPageNumber(),
                p.getPageSize());
    }

    @GetMapping("/{id}")
    RequestDto get(@PathVariable UUID id) {
        return service.get(currentUserProvider.require(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    RequestDto submit(@Valid @RequestBody SubmitRequest body) {
        return service.submit(currentUserProvider.require(), body);
    }

    @PostMapping("/{id}/decisions")
    @PreAuthorize("hasAnyRole('MANAGER', 'TRAINING', 'FINANCE')")
    RequestDto decide(@PathVariable UUID id, @Valid @RequestBody DecisionRequest body) {
        return service.decide(currentUserProvider.require(), id, body);
    }
}
