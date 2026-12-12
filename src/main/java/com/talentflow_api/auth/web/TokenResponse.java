package com.talentflow_api.auth.web;

import com.talentflow_api.common.security.AppRole;
import java.time.Instant;

/**
 * Login result: a single-role bearer token, its lifetime and the signed-in profile.
 *
 * @param expiresIn token lifetime in seconds
 */
public record TokenResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        Instant expiresAt,
        AppRole role,
        CurrentUserResponse user) {}
