package com.talentflow_api.auth.security;

import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

public record JwtCurrentUser(UUID id, String email, AppRole role) implements CurrentUser {

    public static JwtCurrentUser from(Jwt jwt) {
        String roleName = jwt.getClaimAsString("role");
        return new JwtCurrentUser(
                UUID.fromString(jwt.getSubject()), jwt.getClaimAsString("email"), AppRole.valueOf(roleName));
    }
}
