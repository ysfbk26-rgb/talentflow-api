package com.talentflow_api.ifcam.web;

import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.common.web.PageRequests;
import com.talentflow_api.common.web.PageResponse;
import com.talentflow_api.ifcam.service.IfcamDtos.ChangeLineDto;
import com.talentflow_api.ifcam.service.IfcamDtos.SyncRunDetailDto;
import com.talentflow_api.ifcam.service.IfcamDtos.SyncRunDto;
import com.talentflow_api.ifcam.service.IfcamSyncService;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** IFCAM 28-column directory synchronization and Change Report (Training only). */
@RestController
@RequestMapping("/api/v1/ifcam/sync-runs")
@PreAuthorize("hasRole('TRAINING')")
public class IfcamController {

    private static final MediaType CSV = new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8);

    private final IfcamSyncService sync;
    private final CurrentUserProvider currentUserProvider;

    public IfcamController(IfcamSyncService sync, CurrentUserProvider currentUserProvider) {
        this.sync = sync;
        this.currentUserProvider = currentUserProvider;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    SyncRunDto run() {
        CurrentUser user = currentUserProvider.require();
        return sync.run(user.id(), user.role().name(), user.email());
    }

    @GetMapping
    PageResponse<SyncRunDto> list(
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        Pageable p = PageRequests.of(page, size, null);
        return sync.list(p.getPageNumber(), p.getPageSize());
    }

    @GetMapping("/{id}")
    SyncRunDetailDto get(@PathVariable UUID id) {
        return sync.detail(id);
    }

    @GetMapping("/{id}/changes")
    PageResponse<ChangeLineDto> changes(
            @PathVariable UUID id,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String field,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Pageable p = PageRequests.of(page, size, null);
        return sync.changes(id, action, field, search, p.getPageNumber(), p.getPageSize());
    }

    @GetMapping("/{id}/directory.csv")
    ResponseEntity<byte[]> directory(@PathVariable UUID id) {
        SyncRunDto run = sync.get(id);
        return csv(sync.directoryCsv(id), "IFCAM_Directory_" + run.referenceDate() + ".csv");
    }

    @GetMapping("/{id}/change-report.csv")
    ResponseEntity<byte[]> changeReport(@PathVariable UUID id) {
        SyncRunDto run = sync.get(id);
        return csv(sync.changeReportCsv(id), "IFCAM_Change_Report_" + run.referenceDate() + ".csv");
    }

    private static ResponseEntity<byte[]> csv(byte[] body, String fileName) {
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(fileName)
                                .build()
                                .toString())
                .contentType(CSV)
                .body(body);
    }
}
