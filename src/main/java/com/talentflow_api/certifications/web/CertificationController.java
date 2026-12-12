package com.talentflow_api.certifications.web;

import com.talentflow_api.certifications.service.CertificationDtos.CertificationDto;
import com.talentflow_api.certifications.service.CertificationDtos.CertificationFilter;
import com.talentflow_api.certifications.service.CertificationDtos.RejectCertification;
import com.talentflow_api.certifications.service.CertificationDtos.SubmitCertification;
import com.talentflow_api.certifications.service.CertificationService;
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

@RestController
@RequestMapping("/api/v1/certifications")
public class CertificationController {

    private final CertificationService service;
    private final CurrentUserProvider currentUserProvider;

    public CertificationController(CertificationService service, CurrentUserProvider currentUserProvider) {
        this.service = service;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    PageResponse<CertificationDto> list(
            @RequestParam(required = false) String validationState,
            @RequestParam(required = false) Boolean roleRelevant,
            @RequestParam(required = false) UUID employeeId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Pageable p = PageRequests.of(page, size, null);
        return service.list(
                currentUserProvider.require(),
                new CertificationFilter(validationState, roleRelevant, employeeId, search),
                p.getPageNumber(),
                p.getPageSize());
    }

    @GetMapping("/{id}")
    CertificationDto get(@PathVariable UUID id) {
        return service.get(currentUserProvider.require(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CertificationDto submit(@Valid @RequestBody SubmitCertification body) {
        return service.submit(currentUserProvider.require(), body);
    }

    @PostMapping("/{id}/validate")
    @PreAuthorize("hasRole('TRAINING')")
    CertificationDto validate(@PathVariable UUID id) {
        return service.validate(currentUserProvider.require(), id);
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasRole('TRAINING')")
    CertificationDto reject(@PathVariable UUID id, @Valid @RequestBody(required = false) RejectCertification body) {
        return service.reject(currentUserProvider.require(), id, body);
    }
}
