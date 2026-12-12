package com.talentflow_api.auth.security;

import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.config.LearningHubProperties;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    private final JwtEncoder jwtEncoder;
    private final LearningHubProperties properties;

    public JwtService(JwtEncoder jwtEncoder, LearningHubProperties properties) {
        this.jwtEncoder = jwtEncoder;
        this.properties = properties;
    }

    public String issue(UUID userId, String email, AppRole role) {
        return issueToken(userId, email, role).value();
    }

    public IssuedToken issueToken(UUID userId, String email, AppRole role) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(properties.security().jwt().ttl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(userId.toString())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim("email", email)
                .claim("role", role.name())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return new IssuedToken(
                jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue(), expiresAt);
    }

    public long expiresInSeconds() {
        return properties.security().jwt().ttl().toSeconds();
    }
}
