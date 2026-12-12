package com.talentflow_api.auth.security;

import java.time.Instant;

/** Encoded JWT plus its expiry. */
public record IssuedToken(String value, Instant expiresAt) {}
