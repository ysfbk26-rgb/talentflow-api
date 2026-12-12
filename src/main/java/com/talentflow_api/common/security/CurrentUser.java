package com.talentflow_api.common.security;

import java.util.UUID;

public interface CurrentUser {

    UUID id();

    String email();

    AppRole role();

    default boolean hasRole(AppRole role) {
        return role() == role;
    }
}
