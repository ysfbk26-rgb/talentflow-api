package com.talentflow_api.audit.service;

import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.web.PageResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of the append-only audit trail (newest first, filterable). */
@Service
public class AuditQueryService {

    public record AuditFilter(
            String eventType, String entityType, String actorRole, LocalDate from, LocalDate to, String search) {}

    public record AuditEventDto(
            UUID id,
            Instant occurredAt,
            String actorEmail,
            String actorRole,
            String eventType,
            String entityType,
            String entityId,
            String sourceFile,
            Integer sourceRow,
            String message,
            String correlationId) {}

    public record AuditEventDetailDto(AuditEventDto event, String beforeJson, String afterJson) {}

    public record AuditFacetsDto(List<String> eventTypes, List<String> entityTypes, List<String> actorRoles) {}

    private static final String SELECT = """
            select a.id, a.occurred_at, u.email, a.actor_role, a.event_type, a.entity_type, a.entity_id, a.source_file,
                   a.source_row, a.message, a.correlation_id, a.before_state::text as before_json, a.after_state::text as after_json
            from audit_events a left join app_users u on u.id = a.actor_user_id
            """;

    private final JdbcTemplate jdbc;

    public AuditQueryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditEventDto> list(AuditFilter filter, int page, int size) {
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where true");
        if (notBlank(filter.eventType())) {
            where.append(" and a.event_type = ?");
            args.add(filter.eventType().strip());
        }
        if (notBlank(filter.entityType())) {
            where.append(" and a.entity_type = ?");
            args.add(filter.entityType().strip());
        }
        if (notBlank(filter.actorRole())) {
            where.append(" and a.actor_role = ?");
            args.add(filter.actorRole().strip());
        }
        if (filter.from() != null) {
            where.append(" and a.occurred_at >= ?");
            args.add(Timestamp.from(filter.from().atStartOfDay().toInstant(ZoneOffset.UTC)));
        }
        if (filter.to() != null) {
            where.append(" and a.occurred_at < ?");
            args.add(Timestamp.from(filter.to().plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC)));
        }
        if (notBlank(filter.search())) {
            where.append(" and (a.message ilike ? or a.entity_id ilike ? or a.source_file ilike ? or u.email ilike ?)");
            String like = "%" + filter.search().strip() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
            args.add(like);
        }
        long total = jdbc.queryForObject(
                "select count(*) from audit_events a left join app_users u on u.id = a.actor_user_id" + where,
                Long.class,
                args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<AuditEventDto> rows = jdbc.query(
                SELECT + where + " order by a.occurred_at desc, a.id limit ? offset ?",
                (rs, i) -> map(rs),
                pageArgs.toArray());
        return new PageResponse<>(rows, page, size, total, (int) Math.ceil(total / (double) size));
    }

    @Transactional(readOnly = true)
    public AuditEventDetailDto get(UUID id) {
        List<AuditEventDetailDto> rows = jdbc.query(
                SELECT + " where a.id = ?",
                (rs, i) -> new AuditEventDetailDto(map(rs), rs.getString("before_json"), rs.getString("after_json")),
                id);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("Audit event", id);
        }
        return rows.getFirst();
    }

    @Transactional(readOnly = true)
    public AuditFacetsDto facets() {
        return new AuditFacetsDto(
                jdbc.queryForList("select distinct event_type from audit_events order by 1", String.class),
                jdbc.queryForList("select distinct entity_type from audit_events order by 1", String.class),
                jdbc.queryForList(
                        "select distinct actor_role from audit_events where actor_role is not null order by 1",
                        String.class));
    }

    private static AuditEventDto map(ResultSet rs) throws SQLException {
        return new AuditEventDto(
                rs.getObject("id", UUID.class),
                rs.getTimestamp("occurred_at").toInstant(),
                rs.getString("email"),
                rs.getString("actor_role"),
                rs.getString("event_type"),
                rs.getString("entity_type"),
                rs.getString("entity_id"),
                rs.getString("source_file"),
                (Integer) rs.getObject("source_row"),
                rs.getString("message"),
                rs.getString("correlation_id"));
    }

    private static boolean notBlank(String v) {
        return v != null && !v.isBlank();
    }
}
