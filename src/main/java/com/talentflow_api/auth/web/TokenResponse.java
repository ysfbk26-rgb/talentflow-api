package com.talentflow_api.auth.web;

import com.talentflow_api.common.security.AppRole;

public record TokenResponse(String accessToken, String tokenType, long expiresIn, AppRole role) {}
