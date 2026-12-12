package com.talentflow_api.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CurrentUserTest {

    @Test
    void hasRoleComparesTheSingleSessionRole() {
        CurrentUser user = user(AppRole.MANAGER);
        assertThat(user.hasRole(AppRole.MANAGER)).isTrue();
        assertThat(user.hasRole(AppRole.EMPLOYEE)).isFalse();
        assertThat(AppRole.values()).contains(AppRole.FINANCE, AppRole.TRAINING);
    }

    @Test
    void requireFailsWhenNoUserIsBound() {
        CurrentUserProvider empty = Optional::empty;
        assertThatThrownBy(empty::require)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("authenticated");

        CurrentUser bound = user(AppRole.EMPLOYEE);
        CurrentUserProvider present = () -> Optional.of(bound);
        assertThat(present.require()).isSameAs(bound);
    }

    private static CurrentUser user(AppRole role) {
        return new CurrentUser() {
            @Override
            public UUID id() {
                return UUID.fromString("00000000-0000-0000-0000-000000000001");
            }

            @Override
            public String email() {
                return "ada@example.invalid";
            }

            @Override
            public AppRole role() {
                return role;
            }
        };
    }
}
