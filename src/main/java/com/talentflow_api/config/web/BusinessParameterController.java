package com.talentflow_api.config.web;

import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.config.service.BusinessParameterService.ParameterDto;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Business parameters: readable by every session, editable by TRAINING only (audited). */
@RestController
@RequestMapping("/api/v1/parameters")
@Validated
public class BusinessParameterController {

    public record UpdateParameterRequest(@NotNull String value) {}

    private final BusinessParameterService service;
    private final CurrentUserProvider currentUserProvider;

    public BusinessParameterController(BusinessParameterService service, CurrentUserProvider currentUserProvider) {
        this.service = service;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    List<ParameterDto> list() {
        return service.list();
    }

    @GetMapping("/{key}")
    ParameterDto get(@PathVariable String key) {
        return service.get(key);
    }

    @PutMapping("/{key}")
    @PreAuthorize("hasRole('TRAINING')")
    ParameterDto update(@PathVariable String key, @RequestBody UpdateParameterRequest request) {
        return service.update(key, request.value(), role());
    }

    @PostMapping("/{key}/reset")
    @PreAuthorize("hasRole('TRAINING')")
    ParameterDto reset(@PathVariable String key) {
        return service.reset(key, role());
    }

    private String role() {
        return currentUserProvider.require().role().name();
    }
}
