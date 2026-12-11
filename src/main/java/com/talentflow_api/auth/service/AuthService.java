package com.talentflow_api.auth.service;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.auth.security.JwtService;
import com.talentflow_api.auth.web.LoginRequest;
import com.talentflow_api.auth.web.TokenResponse;
import com.talentflow_api.common.error.DomainException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final AppUserRepository appUserRepository;
    private final JwtService jwtService;

    public AuthService(
            AuthenticationManager authenticationManager, AppUserRepository appUserRepository, JwtService jwtService) {
        this.authenticationManager = authenticationManager;
        this.appUserRepository = appUserRepository;
        this.jwtService = jwtService;
    }

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request) {
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.email(), request.password()));
        } catch (AuthenticationException exception) {
            throw new DomainException("invalid-credentials", HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }
        AppUser user = appUserRepository
                .findByEmailIgnoreCase(request.email())
                .orElseThrow(() -> new DomainException(
                        "invalid-credentials", HttpStatus.UNAUTHORIZED, "Invalid email or password"));
        boolean assigned = user.getRoleAssignments().stream()
                .anyMatch(assignment -> assignment.getRole().getCode() == request.role());
        if (!assigned) {
            throw new DomainException(
                    "role-not-assigned", HttpStatus.FORBIDDEN, "The selected role is not assigned to this user");
        }
        String token = jwtService.issue(user.getId(), user.getEmail(), request.role());
        return new TokenResponse(token, "Bearer", jwtService.expiresInSeconds(), request.role());
    }
}
