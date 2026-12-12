package com.talentflow_api.requests.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class ApproverDirectoryTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final ApproverDirectory directory = new ApproverDirectory(jdbc, users);

    private final UUID userId = UUID.randomUUID();
    private final UUID employeeId = UUID.randomUUID();

    @Test
    void appUserResolvesByIdThenEmail() {
        AppUser user = new AppUser();
        user.setId(userId);
        user.setEmail("ada@example.invalid");
        when(users.findById(userId)).thenReturn(Optional.of(user));

        assertThat(directory.appUser(session(userId, "other@example.invalid"))).contains(user);

        when(users.findById(userId)).thenReturn(Optional.empty());
        when(users.findByEmailIgnoreCase("ada@example.invalid")).thenReturn(Optional.of(user));
        assertThat(directory.appUser(session(userId, "ada@example.invalid"))).contains(user);
    }

    @Test
    void centralStageAndConfiguredFlagsFollowDirectoryRules() {
        AppUser user = new AppUser();
        user.setId(userId);
        when(jdbc.queryForList(anyString(), eq(UUID.class), eq(AppRole.TRAINING.name())))
                .thenReturn(List.of(userId));

        assertThat(directory.isConfigured(AppRole.TRAINING, Optional.of(user))).isTrue();
        assertThat(directory.mayActForCentralStage(AppRole.TRAINING, Optional.of(user)))
                .isTrue();

        when(jdbc.queryForList(anyString(), eq(UUID.class), eq(AppRole.FINANCE.name())))
                .thenReturn(List.of());
        assertThat(directory.mayActForCentralStage(AppRole.FINANCE, Optional.of(user)))
                .isTrue();
        assertThat(directory.mayActForCentralStage(AppRole.FINANCE, Optional.empty()))
                .isTrue();
    }

    @Test
    void stageRecipientsIncludeManagerAndFallbackRoleHolders() {
        UUID managerId = UUID.randomUUID();
        when(jdbc.queryForList(anyString(), eq(UUID.class), eq(AppRole.MANAGER.name())))
                .thenReturn(List.of(employeeId));
        assertThat(directory.stageRecipients(AppRole.MANAGER, managerId))
                .containsExactlyInAnyOrder(managerId, employeeId);

        when(jdbc.queryForList(anyString(), eq(UUID.class), eq(AppRole.TRAINING.name())))
                .thenReturn(List.of())
                .thenReturn(List.of(employeeId));
        assertThat(directory.stageRecipients(AppRole.TRAINING, null)).containsExactly(employeeId);
    }

    private static CurrentUser session(UUID id, String email) {
        return new CurrentUser() {
            @Override
            public UUID id() {
                return id;
            }

            @Override
            public String email() {
                return email;
            }

            @Override
            public AppRole role() {
                return AppRole.MANAGER;
            }
        };
    }
}
