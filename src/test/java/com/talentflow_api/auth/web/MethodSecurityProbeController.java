package com.talentflow_api.auth.web;

import org.springframework.context.annotation.Profile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("test")
@RequestMapping("/api/v1/probes")
public class MethodSecurityProbeController {

    @GetMapping("/training")
    @PreAuthorize("hasRole('TRAINING')")
    public String training() {
        return "ok";
    }
}
