package com.talentflow_api.auth.web;

import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import java.util.UUID;

public record CurrentUserResponse(UUID id, String email, AppRole role) {

    public static CurrentUserResponse from(CurrentUser user) {
        return new CurrentUserResponse(user.id(), user.email(), user.role());
    }
}
