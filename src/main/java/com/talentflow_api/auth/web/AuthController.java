package com.talentflow_api.auth.web;

import com.talentflow_api.auth.service.AuthService;
import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.config.LearningHubProperties;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final CurrentUserProvider currentUserProvider;
    private final LearningHubProperties properties;

    public AuthController(
            AuthService authService, CurrentUserProvider currentUserProvider, LearningHubProperties properties) {
        this.authService = authService;
        this.currentUserProvider = currentUserProvider;
        this.properties = properties;
    }

    @PostMapping("/login")
    TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    /** Public: tells the login page whether to show the demo account picker. Never returns the password. */
    @GetMapping("/demo")
    DemoModeResponse demo() {
        return new DemoModeResponse(properties.security().seedDemoUsers());
    }

    record DemoModeResponse(boolean enabled) {}

    @GetMapping("/me")
    CurrentUserResponse me() {
        return authService.currentProfile(currentUserProvider.require());
    }
}
