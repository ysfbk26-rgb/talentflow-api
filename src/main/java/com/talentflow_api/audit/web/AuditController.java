package com.talentflow_api.audit.web;

import com.talentflow_api.audit.service.AuditQueryService;
import com.talentflow_api.audit.service.AuditQueryService.AuditEventDetailDto;
import com.talentflow_api.audit.service.AuditQueryService.AuditEventDto;
import com.talentflow_api.audit.service.AuditQueryService.AuditFacetsDto;
import com.talentflow_api.audit.service.AuditQueryService.AuditFilter;
import com.talentflow_api.common.web.PageRequests;
import com.talentflow_api.common.web.PageResponse;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Audit trail inspection (Training and Finance). */
@RestController
@RequestMapping("/api/v1/audit")
@PreAuthorize("hasAnyRole('TRAINING', 'FINANCE')")
public class AuditController {

    private final AuditQueryService audit;

    public AuditController(AuditQueryService audit) {
        this.audit = audit;
    }

    @GetMapping("/events")
    PageResponse<AuditEventDto> events(
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String actorRole,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Pageable p = PageRequests.of(page, size, null);
        return audit.list(
                new AuditFilter(eventType, entityType, actorRole, from, to, search),
                p.getPageNumber(),
                p.getPageSize());
    }

    @GetMapping("/events/{id}")
    AuditEventDetailDto event(@PathVariable UUID id) {
        return audit.get(id);
    }

    @GetMapping("/facets")
    AuditFacetsDto facets() {
        return audit.facets();
    }
}
