package com.talentflow_api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.notifications.service.ReminderService.ReminderRequest;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.repository.EmployeeRepository;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

class ReminderServiceTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final EmployeeRepository employees = mock(EmployeeRepository.class);
    private final EmployeeIdentityResolver identities = mock(EmployeeIdentityResolver.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final AuditTrail auditTrail = mock(AuditTrail.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-12T10:00:00Z"), ZoneOffset.UTC);
    private final ReminderService service =
            new ReminderService(jdbc, employees, identities, notifications, auditTrail, clock);

    @Test
    void defaultMessageCoversQuietAndOutstandingObligations() {
        assertThat(ReminderService.defaultMessage(0, 0)).contains("Friendly reminder");
        assertThat(ReminderService.defaultMessage(2, 1)).contains("2 overdue").contains("1 at-risk");
    }

    @Test
    void rejectsEmployeesAndUnlinkedManagers() {
        UUID targetId = UUID.randomUUID();
        assertThatThrownBy(() -> service.remind(user(AppRole.EMPLOYEE), targetId, null))
                .isInstanceOf(DomainException.class)
                .extracting(ex -> ((DomainException) ex).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);

        when(employees.findById(targetId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.remind(user(AppRole.TRAINING), targetId, null))
                .isInstanceOf(ResourceNotFoundException.class);

        Employee target = employee(targetId, "Grace Hopper", null);
        when(employees.findById(targetId)).thenReturn(Optional.of(target));
        when(identities.findUnique("ada@example.invalid")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.remind(user(AppRole.MANAGER), targetId, new ReminderRequest("  ")))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("not linked");

        Employee someoneElse = employee(UUID.randomUUID(), "Other", null);
        target.setManager(someoneElse);
        Employee manager = employee(UUID.randomUUID(), "Ada", null);
        when(identities.findUnique("ada@example.invalid")).thenReturn(Optional.of(manager));
        assertThatThrownBy(() -> service.remind(user(AppRole.MANAGER), targetId, null))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("direct reports");
    }

    @Test
    void trainingSendsTruncatedCustomMessageAndManagerSendsDefault() {
        UUID targetId = UUID.randomUUID();
        Employee manager = employee(UUID.randomUUID(), "Ada Lovelace", null);
        Employee target = employee(targetId, "Grace Hopper", manager);
        when(employees.findById(targetId)).thenReturn(Optional.of(target));
        when(identities.findUnique("ada@example.invalid")).thenReturn(Optional.of(manager));
        when(jdbc.queryForMap(anyString(), eq(targetId))).thenReturn(Map.of("nc", 1, "ar", 2));
        UUID notificationId = UUID.randomUUID();
        when(jdbc.queryForObject(anyString(), eq(UUID.class), anyString())).thenReturn(notificationId);

        var custom = service.remind(user(AppRole.TRAINING), targetId, new ReminderRequest("x".repeat(2500)));
        assertThat(custom.message()).hasSize(2000);
        assertThat(custom.notificationId()).isEqualTo(notificationId);
        assertThat(custom.sentByRole()).isEqualTo("TRAINING");
        assertThat(custom.sentAt()).isEqualTo(clock.instant());
        assertThat(custom.nonCompliantObligations()).isEqualTo(1);
        verify(notifications).notify(any());
        verify(auditTrail).record(any());

        when(jdbc.queryForMap(anyString(), eq(targetId))).thenReturn(Map.of("nc", 0L, "ar", 0));
        var quiet = service.remind(user(AppRole.MANAGER), targetId, new ReminderRequest(null));
        assertThat(quiet.message()).contains("Friendly reminder");
        assertThat(quiet.employeeName()).isEqualTo("Grace Hopper");
    }

    private static Employee employee(UUID id, String name, Employee manager) {
        Employee employee = new Employee();
        employee.setId(id);
        employee.setFullName(name);
        employee.setManager(manager);
        return employee;
    }

    private static CurrentUser user(AppRole role) {
        return new CurrentUser() {
            @Override
            public UUID id() {
                return UUID.randomUUID();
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
