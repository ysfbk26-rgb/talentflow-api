package com.talentflow_api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.notifications.service.NotificationService.NewNotification;
import com.talentflow_api.notifications.service.NotificationService.NotificationDto;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import com.talentflow_api.requests.domain.NotificationType;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class NotificationServiceTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final EmployeeIdentityResolver identities = mock(EmployeeIdentityResolver.class);
    private final NotificationService service = new NotificationService(jdbc, identities);
    private final UUID employeeId = UUID.randomUUID();
    private final CurrentUser user = user();

    @BeforeEach
    void linkEmployee() {
        Employee employee = new Employee();
        employee.setId(employeeId);
        when(identities.findUnique(user.email())).thenReturn(Optional.of(employee));
    }

    @Test
    void notifySkipsMissingRecipientAndReportsInsertOutcome() {
        NewNotification missing = notification(null, "key", "title", "body");
        assertThat(service.notify(missing)).isFalse();

        when(jdbc.update(anyString(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(0, 1);
        assertThat(service.notify(notification(employeeId, "k", "t", null))).isFalse();
        assertThat(service.notify(notification(employeeId, "k2", "t", "body"))).isTrue();
    }

    @Test
    void notifyTruncatesLongEventKeyTitleAndBody() {
        when(jdbc.update(anyString(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(1);
        String longKey = "k".repeat(250);
        String longTitle = "t".repeat(300);
        String longBody = "b".repeat(5000);
        assertThat(service.notify(new NewNotification(
                        employeeId,
                        null,
                        NotificationType.REMINDER,
                        longTitle,
                        longBody,
                        "Employee",
                        employeeId.toString(),
                        longKey)))
                .isTrue();
        verify(jdbc).update(anyString(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void listReturnsEmptyWhenTheUserHasNoEmployee() {
        when(identities.findUnique(user.email())).thenReturn(Optional.empty());
        assertThat(service.list(user, false, 1, 10).totalElements()).isZero();
        assertThat(service.unreadCount(user).unreadCount()).isZero();
        assertThat(service.markAllRead(user).unreadCount()).isZero();
    }

    @Test
    void listMapsRowsAndUnreadFilter() throws Exception {
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenReturn(null, 3L);
        UUID id = UUID.randomUUID();
        Instant created = Instant.parse("2026-12-01T00:00:00Z");
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            RowMapper<NotificationDto> mapper = invocation.getArgument(1);
            ResultSet rs = mock(ResultSet.class);
            when(rs.getObject(1, UUID.class)).thenReturn(id);
            when(rs.getString(2)).thenReturn("REMINDER");
            when(rs.getString(3)).thenReturn("MANAGER");
            when(rs.getString(4)).thenReturn("Title");
            when(rs.getString(5)).thenReturn("Body");
            when(rs.getString(6)).thenReturn("Employee");
            when(rs.getString(7)).thenReturn(employeeId.toString());
            when(rs.getTimestamp(8)).thenReturn(Timestamp.from(created));
            when(rs.getTimestamp(9)).thenReturn(null);
            return java.util.List.of(mapper.mapRow(rs, 0));
        });

        var emptyTotal = service.list(user, true, 1, 2);
        assertThat(emptyTotal.totalElements()).isZero();
        assertThat(emptyTotal.content()).hasSize(1);
        assertThat(emptyTotal.content().getFirst().readAt()).isNull();
        assertThat(emptyTotal.content().getFirst().createdAt()).isEqualTo(created);

        var page = service.list(user, false, 1, 2);
        assertThat(page.totalElements()).isEqualTo(3);
        assertThat(page.totalPages()).isEqualTo(2);
    }

    @Test
    void unreadCountAndMarkRead() {
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenReturn(4L);
        assertThat(service.unreadCount(user).unreadCount()).isEqualTo(4);

        UUID id = UUID.randomUUID();
        when(jdbc.update(anyString(), any(), any(), any())).thenReturn(0);
        assertThatThrownBy(() -> service.markRead(user, id)).isInstanceOf(ResourceNotFoundException.class);

        when(jdbc.update(anyString(), any(), any(), any())).thenReturn(1);
        service.markRead(user, id);

        when(identities.findUnique(user.email())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.markRead(user, id)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void markAllReadUpdatesVisibleRows() {
        service.markAllRead(user);
        verify(jdbc).update(anyString(), eq(employeeId), eq(AppRole.MANAGER.name()));
    }

    private static NewNotification notification(UUID recipient, String key, String title, String body) {
        return new NewNotification(
                recipient, AppRole.MANAGER, NotificationType.REMINDER, title, body, "Employee", "1", key);
    }

    private static CurrentUser user() {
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
                return AppRole.MANAGER;
            }
        };
    }
}
