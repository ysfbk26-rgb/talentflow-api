package com.talentflow_api.imports.web;

import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.common.web.PageRequests;
import com.talentflow_api.common.web.PageResponse;
import com.talentflow_api.imports.domain.ImportDisposition;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.service.DiagnosticSeverity;
import com.talentflow_api.imports.service.ImportBatchSummary;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.ImportOrchestrationService;
import com.talentflow_api.imports.service.ImportQueryService;
import com.talentflow_api.imports.service.ImportQueryService.ImportBatchDetail;
import com.talentflow_api.imports.service.ImportQueryService.ImportDiagnostic;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Training-only import endpoints. */
@RestController
@RequestMapping("/api/v1/imports")
@PreAuthorize("hasRole('TRAINING')")
public class ImportController {

    private final ImportOrchestrationService orchestrationService;
    private final ImportQueryService queryService;
    private final CurrentUserProvider currentUserProvider;

    public ImportController(
            ImportOrchestrationService orchestrationService,
            ImportQueryService queryService,
            CurrentUserProvider currentUserProvider) {
        this.orchestrationService = orchestrationService;
        this.queryService = queryService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/source-types")
    Set<ImportSourceType> sourceTypes() {
        return orchestrationService.supportedSourceTypes();
    }

    @PostMapping(path = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ImportBatchSummary upload(
            @RequestParam ImportSourceType sourceType,
            @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) String periodLabel) {
        if (file.isEmpty()) {
            throw new DomainException("empty-file", HttpStatus.BAD_REQUEST, "The uploaded file is empty");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException exception) {
            throw new DomainException("unreadable-file", HttpStatus.BAD_REQUEST, "The uploaded file could not be read");
        }
        String actor = currentUserProvider.require().email();
        return orchestrationService.importFile(sourceType, file.getOriginalFilename(), content, periodLabel, actor);
    }

    @GetMapping("/batches")
    PageResponse<ImportBatchSummary> batches(
            @RequestParam(required = false) ImportSourceType sourceType,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return PageResponse.from(queryService.batches(
                sourceType, PageRequests.of(page, size, Sort.by(Sort.Direction.DESC, "startedAt"))));
    }

    @GetMapping("/batches/{id}")
    ImportBatchDetail batch(@PathVariable UUID id) {
        return queryService.batch(id);
    }

    @GetMapping("/batches/{id}/diagnostics")
    PageResponse<ImportDiagnostic> diagnostics(
            @PathVariable UUID id,
            @RequestParam(required = false) DiagnosticSeverity severity,
            @RequestParam(required = false) ImportDisposition disposition,
            @RequestParam(required = false) ImportDiagnosticCode code,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return PageResponse.from(queryService.diagnostics(
                id, severity, disposition, code, PageRequests.of(page, size, Sort.by("sourceRowNumber"))));
    }
}
