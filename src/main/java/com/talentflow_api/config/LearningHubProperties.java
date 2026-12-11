package com.talentflow_api.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record LearningHubProperties(Cors cors, Security security) {

    public record Cors(List<String> allowedOrigins) {}

    public record Security(Jwt jwt, boolean seedDemoUsers, String demoPassword) {

        public record Jwt(String secret, Duration ttl) {}
    }
}
