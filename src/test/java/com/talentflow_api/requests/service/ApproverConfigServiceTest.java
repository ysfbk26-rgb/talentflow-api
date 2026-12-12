package com.talentflow_api.requests.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.requests.repository.ApproverIdentityRepository;
import com.talentflow_api.requests.service.RequestDtos.ApproverDto;
import com.talentflow_api.requests.service.RequestDtos.ApproverRoleDto;
import com.talentflow_api.requests.service.RequestDtos.ApproverUpdate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class ApproverConfigServiceTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ApproverIdentityRepository identities = mock(ApproverIdentityRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final AuditTrail auditTrail = mock(AuditTrail.class);
    private final ApproverConfigService service = new ApproverConfigService(jdbc, identities, users, auditTrail);

    private final UUID userId = UUID.randomUUID();

    @Test
    void listDescribesEachApprovalStage() {
        stubApproverQueries(List.of());
        assertThat(service.list())
                .hasSize(3)
                .extracting(ApproverRoleDto::role)
                .containsExactly("MANAGER", "TRAINING", "FINANCE");
    }

    @Test
    void candidatesMapsJdbcRows() {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(AppRole.TRAINING.name())))
                .thenAnswer(invocation -> {
                    @SuppressWarnings("unchecked")
                    RowMapper<ApproverDto> mapper = invocation.getArgument(1);
                    return List.of(mapper.mapRow(candidateRow(), 0));
                });

        List<ApproverDto> candidates = service.candidates(AppRole.TRAINING);
        assertThat(candidates).hasSize(1);
        assertThat(candidates.getFirst().email()).isEqualTo("trainer@example.invalid");
    }

    @Test
    void updateAssignsApproverOrFailsValidation() {
        stubApproverQueries(List.of());
        AppUser user = appUser();
        when(users.findById(userId)).thenReturn(Optional.of(user));
        when(identities.findByRoleCodeAndActiveTrue(AppRole.TRAINING)).thenReturn(List.of());
        when(identities.findAll()).thenReturn(List.of());

        assertThat(service.update(AppRole.TRAINING, new ApproverUpdate(null, userId, null), "TRAINING"))
                .isNotEmpty();
        verify(auditTrail).record(any());

        assertThatThrownBy(() -> service.update(AppRole.EMPLOYEE, new ApproverUpdate(null, userId, null), "TRAINING"))
                .isInstanceOf(DomainException.class);

        assertThatThrownBy(() -> service.update(AppRole.FINANCE, new ApproverUpdate(null, null, "  "), "TRAINING"))
                .isInstanceOf(DomainException.class);

        UUID missing = UUID.randomUUID();
        when(users.findById(missing)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.update(AppRole.FINANCE, new ApproverUpdate(null, missing, null), "TRAINING"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private void stubApproverQueries(List<ApproverDto> rows) {
        when(jdbc.query(anyString(), any(RowMapper.class), anyString())).thenReturn(rows);
    }

    private AppUser appUser() {
        AppUser user = new AppUser();
        user.setId(userId);
        user.setEmail("trainer@example.invalid");
        user.setEnabled(true);
        return user;
    }

    private static java.sql.ResultSet candidateRow() throws Exception {
        java.sql.ResultSet rs = mock(java.sql.ResultSet.class);
        UUID id = UUID.randomUUID();
        when(rs.getObject(1, UUID.class)).thenReturn(id);
        when(rs.getString(2)).thenReturn("trainer@example.invalid");
        when(rs.getObject(3, UUID.class)).thenReturn(UUID.randomUUID());
        when(rs.getString(4)).thenReturn("Trainer");
        when(rs.getBoolean(5)).thenReturn(true);
        return rs;
    }
}
