package com.talentflow_api.compliance.web;

import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.common.web.PageRequests;
import com.talentflow_api.common.web.PageResponse;
import com.talentflow_api.compliance.service.ComplianceDtos.EmployeeComplianceSummaryDto;
import com.talentflow_api.compliance.service.ComplianceDtos.LearningPathProgressDto;
import com.talentflow_api.compliance.service.ComplianceDtos.ObligationDto;
import com.talentflow_api.compliance.service.ComplianceDtos.PiforRuleDto;
import com.talentflow_api.compliance.service.ComplianceEngineService;
import com.talentflow_api.compliance.service.ComplianceEngineService.RecomputeResult;
import com.talentflow_api.compliance.service.ComplianceQueryService;
import com.talentflow_api.compliance.service.ComplianceQueryService.ObligationFilter;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Compliance obligations, employee summaries, learning path progress and PIFOR rules (role-scoped). */
@RestController
@RequestMapping("/api/v1/compliance")
public class ComplianceController {

    private final ComplianceQueryService queries;
    private final ComplianceEngineService engine;
    private final CurrentUserProvider currentUserProvider;

    public ComplianceController(
            ComplianceQueryService queries, ComplianceEngineService engine, CurrentUserProvider currentUserProvider) {
        this.queries = queries;
        this.engine = engine;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/obligations")
    PageResponse<ObligationDto> obligations(
            @RequestParam(required = false) String complianceState,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) UUID businessUnitId,
            @RequestParam(required = false) UUID employeeId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Pageable pageable = PageRequests.of(page, size, null);
        return queries.obligations(
                currentUserProvider.require(),
                new ObligationFilter(complianceState, source, businessUnitId, employeeId, search),
                pageable.getPageNumber(),
                pageable.getPageSize());
    }

    @GetMapping("/obligations/export.csv")
    @PreAuthorize("hasAnyRole('EMPLOYEE', 'MANAGER', 'TRAINING')")
    org.springframework.http.ResponseEntity<byte[]> exportObligations(
            @RequestParam(required = false) String complianceState,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) UUID businessUnitId,
            @RequestParam(required = false) UUID employeeId,
            @RequestParam(required = false) String search) {
        byte[] body = queries.obligationsCsv(
                currentUserProvider.require(),
                new ObligationFilter(complianceState, source, businessUnitId, employeeId, search));
        return org.springframework.http.ResponseEntity.ok()
                .header(
                        org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        org.springframework.http.ContentDisposition.attachment()
                                .filename("compliance-obligations.csv")
                                .build()
                                .toString())
                .contentType(
                        new org.springframework.http.MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .body(body);
    }

    @GetMapping("/employees/{employeeId}/summary")
    EmployeeComplianceSummaryDto summary(@PathVariable UUID employeeId) {
        return queries.employeeSummary(currentUserProvider.require(), employeeId);
    }

    @GetMapping("/learning-paths/progress")
    List<LearningPathProgressDto> learningPaths(@RequestParam(required = false) UUID employeeId) {
        return queries.learningPathProgress(currentUserProvider.require(), employeeId);
    }

    @GetMapping("/pifor-rules")
    @PreAuthorize("hasAnyRole('TRAINING', 'MANAGER')")
    List<PiforRuleDto> piforRules() {
        return queries.piforRules();
    }

    @PostMapping("/recompute")
    @PreAuthorize("hasRole('TRAINING')")
    RecomputeResult recompute() {
        return engine.recompute(currentUserProvider.require().role().name());
    }
}
