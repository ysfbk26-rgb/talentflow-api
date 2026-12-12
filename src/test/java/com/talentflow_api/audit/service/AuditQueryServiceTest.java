package com.talentflow_api.audit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.talentflow_api.audit.service.AuditQueryService.AuditEventDetailDto;
import com.talentflow_api.audit.service.AuditQueryService.AuditFilter;
import com.talentflow_api.common.error.ResourceNotFoundException;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class AuditQueryServiceTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final AuditQueryService service = new AuditQueryService(jdbc);

    @Test
    void listAppliesEveryFilterAndMapsRows() throws Exception {
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenReturn(2L);
        UUID id = UUID.randomUUID();
        Instant when = Instant.parse("2026-06-01T12:00:00Z");
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(row(id, when), 0));
        });

        AuditFilter filter = new AuditFilter(
                " LOGIN ", " Employee ", " MANAGER ", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 1), " ada ");
        var page = service.list(filter, 0, 20);

        assertThat(page.totalElements()).isEqualTo(2);
        assertThat(page.totalPages()).isEqualTo(1);
        assertThat(page.content().getFirst().id()).isEqualTo(id);
        assertThat(page.content().getFirst().occurredAt()).isEqualTo(when);
        assertThat(page.content().getFirst().actorEmail()).isEqualTo("ada@example.invalid");
        assertThat(page.content().getFirst().sourceRow()).isEqualTo(4);
    }

    @Test
    void listIgnoresBlankFilters() throws Exception {
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenReturn(0L);
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());

        var page = service.list(new AuditFilter("  ", null, "", null, null, "\t"), 2, 5);

        assertThat(page.content()).isEmpty();
        assertThat(page.page()).isEqualTo(2);
        assertThat(page.totalPages()).isZero();
    }

    @Test
    void getReturnsDetailOrNotFound() throws Exception {
        UUID id = UUID.randomUUID();
        Instant when = Instant.parse("2026-06-01T12:00:00Z");
        when(jdbc.query(anyString(), any(RowMapper.class), eq(id))).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            RowMapper<AuditEventDetailDto> mapper = invocation.getArgument(1);
            ResultSet rs = row(id, when);
            when(rs.getString("before_json")).thenReturn("{\"a\":1}");
            when(rs.getString("after_json")).thenReturn(null);
            return List.of(mapper.mapRow(rs, 0));
        });

        AuditEventDetailDto detail = service.get(id);
        assertThat(detail.beforeJson()).isEqualTo("{\"a\":1}");
        assertThat(detail.afterJson()).isNull();
        assertThat(detail.event().eventType()).isEqualTo("LOGIN");

        UUID missing = UUID.randomUUID();
        when(jdbc.query(anyString(), any(RowMapper.class), eq(missing))).thenReturn(List.of());
        assertThatThrownBy(() -> service.get(missing)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void facetsReadsDistinctLists() {
        when(jdbc.queryForList(anyString(), eq(String.class)))
                .thenReturn(List.of("LOGIN"), List.of("Employee"), List.of("MANAGER"));
        var facets = service.facets();
        assertThat(facets.eventTypes()).containsExactly("LOGIN");
        assertThat(facets.entityTypes()).containsExactly("Employee");
        assertThat(facets.actorRoles()).containsExactly("MANAGER");
    }

    private static ResultSet row(UUID id, Instant when) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject("id", UUID.class)).thenReturn(id);
        when(rs.getTimestamp("occurred_at")).thenReturn(Timestamp.from(when));
        when(rs.getString("email")).thenReturn("ada@example.invalid");
        when(rs.getString("actor_role")).thenReturn("MANAGER");
        when(rs.getString("event_type")).thenReturn("LOGIN");
        when(rs.getString("entity_type")).thenReturn("Employee");
        when(rs.getString("entity_id")).thenReturn("e1");
        when(rs.getString("source_file")).thenReturn("hr.csv");
        when(rs.getObject("source_row")).thenReturn(4);
        when(rs.getString("message")).thenReturn("signed in");
        when(rs.getString("correlation_id")).thenReturn("c1");
        return rs;
    }
}
