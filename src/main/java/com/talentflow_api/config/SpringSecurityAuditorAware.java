package com.talentflow_api.config;

import com.talentflow_api.common.security.CurrentUserProvider;
import java.util.Optional;
import org.springframework.data.domain.AuditorAware;
import org.springframework.stereotype.Component;

@Component
public class SpringSecurityAuditorAware implements AuditorAware<String> {

    private final CurrentUserProvider currentUserProvider;

    public SpringSecurityAuditorAware(CurrentUserProvider currentUserProvider) {
        this.currentUserProvider = currentUserProvider;
    }

    @Override
    public Optional<String> getCurrentAuditor() {
        return currentUserProvider.get().map(user -> user.email()).or(() -> Optional.of("system"));
    }
}
