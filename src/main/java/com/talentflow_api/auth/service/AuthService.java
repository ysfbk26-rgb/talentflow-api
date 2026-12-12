package com.talentflow_api.auth.service;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.auth.security.IssuedToken;
import com.talentflow_api.auth.security.JwtService;
import com.talentflow_api.auth.web.CurrentUserResponse;
import com.talentflow_api.auth.web.CurrentUserResponse.LinkedEmployee;
import com.talentflow_api.auth.web.LoginRequest;
import com.talentflow_api.auth.web.TokenResponse;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import java.util.List;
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
    private final EmployeeIdentityResolver identityResolver;

    public AuthService(
            AuthenticationManager authenticationManager,
            AppUserRepository appUserRepository,
            JwtService jwtService,
            EmployeeIdentityResolver identityResolver) {
        this.authenticationManager = authenticationManager;
        this.appUserRepository = appUserRepository;
        this.jwtService = jwtService;
        this.identityResolver = identityResolver;
    }

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request) {
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.email(), request.password()));
        } catch (AuthenticationException exception) {
            throw invalidCredentials();
        }
        AppUser user =
                appUserRepository.findByEmailIgnoreCase(request.email()).orElseThrow(AuthService::invalidCredentials);
        boolean assigned = user.getRoleAssignments().stream()
                .anyMatch(assignment -> assignment.getRole().getCode() == request.role());
        if (!assigned) {
            throw new DomainException(
                    "role-not-assigned", HttpStatus.FORBIDDEN, "The selected role is not assigned to this user");
        }
        IssuedToken token = jwtService.issueToken(user.getId(), user.getEmail(), request.role());
        return new TokenResponse(
                token.value(),
                "Bearer",
                jwtService.expiresInSeconds(),
                token.expiresAt(),
                request.role(),
                profile(user, request.role()));
    }

    @Transactional(readOnly = true)
    public CurrentUserResponse currentProfile(CurrentUser current) {
        return appUserRepository
                .findWithRolesAndEmployeeById(current.id())
                .map(user -> profile(user, current.role()))
                .orElseThrow(() -> new DomainException(
                        "unknown-user", HttpStatus.UNAUTHORIZED, "The session user no longer exists"));
    }

    CurrentUserResponse profile(AppUser user, AppRole selectedRole) {
        List<AppRole> roles = user.getRoleAssignments().stream()
                .map(assignment -> assignment.getRole().getCode())
                .distinct()
                .sorted()
                .toList();
        Employee employee = user.getEmployee() != null
                ? user.getEmployee()
                : identityResolver.findUnique(user.getEmail()).orElse(null);
        return new CurrentUserResponse(user.getId(), user.getEmail(), selectedRole, roles, linked(employee));
    }

    static LinkedEmployee linked(Employee employee) {
        if (employee == null) {
            return null;
        }
        Employee manager = employee.getManager();
        return new LinkedEmployee(
                employee.getId(),
                employee.getFullName(),
                employee.getJobTitle(),
                employee.getPrimaryBusinessUnit() == null
                        ? null
                        : employee.getPrimaryBusinessUnit().getCanonicalName(),
                manager == null ? null : manager.getId(),
                manager == null ? null : manager.getFullName(),
                employee.isActive());
    }

    private static DomainException invalidCredentials() {
        return new DomainException("invalid-credentials", HttpStatus.UNAUTHORIZED, "Invalid email or password");
    }
}
