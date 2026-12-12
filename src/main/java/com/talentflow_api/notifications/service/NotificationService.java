package com.talentflow_api.notifications.service;

import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.common.web.PageResponse;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import com.talentflow_api.requests.domain.NotificationType;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * In-application notifications. Each business event has a stable {@code eventKey}; inserting the same key twice is a
 * silent no-op, so retries and re-imports never duplicate. Import handlers never call this service, so the first data
 * load creates no retrospective notifications.
 */
@Service
public class NotificationService {

    public record NotificationDto(
            UUID id,
            String notificationType,
            String recipientRole,
            String title,
            String body,
            String relatedEntityType,
            String relatedEntityId,
            Instant createdAt,
            Instant readAt) {}

    public record UnreadCountDto(long unreadCount) {}

    public record NewNotification(
            UUID recipientEmployeeId,
            AppRole recipientRole,
            NotificationType type,
            String title,
            String body,
            String relatedEntityType,
            String relatedEntityId,
            String eventKey) {}

    private final JdbcTemplate jdbc;
    private final EmployeeIdentityResolver identityResolver;

    public NotificationService(JdbcTemplate jdbc, EmployeeIdentityResolver identityResolver) {
        this.jdbc = jdbc;
        this.identityResolver = identityResolver;
    }

    /** @return true when inserted, false when the eventKey already existed (never throws on duplicates). */
    @Transactional
    public boolean notify(NewNotification n) {
        if (n.recipientEmployeeId() == null) {
            return false;
        }
        String key = n.eventKey().length() > 200 ? n.eventKey().substring(0, 200) : n.eventKey();
        int rows = jdbc.update(
                """
                insert into notifications (id, recipient_employee_id, recipient_role, notification_type, title, body,
                    related_entity_type, related_entity_id, event_key, created_at, updated_at, created_by, updated_by)
                values (gen_random_uuid(), ?, ?, ?, ?, ?, ?, ?, ?, now(), now(), 'system', 'system')
                on conflict (event_key) do nothing
                """,
                n.recipientEmployeeId(),
                n.recipientRole() == null ? null : n.recipientRole().name(),
                n.type().name(),
                truncate(n.title(), 250),
                truncate(n.body(), 4000),
                n.relatedEntityType(),
                n.relatedEntityId(),
                key);
        return rows > 0;
    }

    private Optional<UUID> employeeOf(CurrentUser user) {
        return identityResolver.findUnique(user.email()).map(e -> e.getId());
    }

    /** Personal notifications (no role) plus those addressed to the session's selected role. */
    private static final String VISIBLE =
            " recipient_employee_id = ? and (recipient_role is null or recipient_role = ?)";

    @Transactional(readOnly = true)
    // S2077 reviewed: every user-supplied value is bound through a '?' JDBC parameter; only compile-time constant
    // SQL fragments (static column names, scope/filter clauses) are concatenated, never request input.
    @SuppressWarnings("java:S2077")
    public PageResponse<NotificationDto> list(CurrentUser user, boolean unreadOnly, int page, int size) {
        Optional<UUID> employee = employeeOf(user);
        if (employee.isEmpty()) {
            return new PageResponse<>(List.of(), page, size, 0, 0);
        }
        List<Object> args = new ArrayList<>(List.of(employee.get(), user.role().name()));
        String where = " where" + VISIBLE + (unreadOnly ? " and read_at is null" : "");
        Long total = jdbc.queryForObject("select count(*) from notifications" + where, Long.class, args.toArray());
        args.add(size);
        args.add((long) page * size);
        List<NotificationDto> content = jdbc.query(
                "select id, notification_type, recipient_role, title, body, related_entity_type, related_entity_id,"
                        + " created_at, read_at from notifications" + where
                        + " order by created_at desc, id limit ? offset ?",
                (rs, i) -> new NotificationDto(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getString(6),
                        rs.getString(7),
                        instant(rs.getTimestamp(8)),
                        instant(rs.getTimestamp(9))),
                args.toArray());
        long t = total == null ? 0 : total;
        return new PageResponse<>(content, page, size, t, (int) ((t + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public UnreadCountDto unreadCount(CurrentUser user) {
        return employeeOf(user)
                .map(id -> new UnreadCountDto(jdbc.queryForObject(
                        "select count(*) from notifications where" + VISIBLE + " and read_at is null",
                        Long.class,
                        id,
                        user.role().name())))
                .orElse(new UnreadCountDto(0));
    }

    @Transactional
    public void markRead(CurrentUser user, UUID id) {
        UUID employee = employeeOf(user).orElseThrow(() -> new ResourceNotFoundException("Notification", id));
        int found = jdbc.update(
                "update notifications set read_at = coalesce(read_at, now()), updated_at = now() where id = ? and"
                        + VISIBLE,
                id,
                employee,
                user.role().name());
        if (found == 0) {
            throw new ResourceNotFoundException("Notification", id);
        }
    }

    @Transactional
    public UnreadCountDto markAllRead(CurrentUser user) {
        employeeOf(user)
                .ifPresent(employee -> jdbc.update(
                        "update notifications set read_at = now(), updated_at = now() where" + VISIBLE
                                + " and read_at is null",
                        employee,
                        user.role().name()));
        return new UnreadCountDto(0);
    }

    private static Instant instant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
