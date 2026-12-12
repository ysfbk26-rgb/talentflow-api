package com.talentflow_api.common.security;

import java.util.Optional;

public interface CurrentUserProvider {

    Optional<CurrentUser> get();

    default CurrentUser require() {
        return get().orElseThrow(() -> new IllegalStateException("No authenticated user is bound to this request"));
    }
}
