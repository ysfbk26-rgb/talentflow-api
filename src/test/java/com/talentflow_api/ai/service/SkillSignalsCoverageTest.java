package com.talentflow_api.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;

class SkillSignalsCoverageTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final SkillSignals signals = new SkillSignals(jdbc);
    private final UUID courseId = UUID.randomUUID();
    private final UUID employeeId = UUID.randomUUID();

    @BeforeEach
    void stubQueries() throws Exception {
        doAnswer(invocation -> {
                    RowCallbackHandler handler = invocation.getArgument(1);
                    handler.processRow(courseRow(courseId, "Introduction to Docker", new BigDecimal("2.5")));
                    handler.processRow(courseRow(UUID.randomUUID(), "   ", null));
                    return null;
                })
                .when(jdbc)
                .query(anyString(), any(RowCallbackHandler.class));

        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return java.util.List.of(mapper.mapRow(personRow("  "), 0), mapper.mapRow(personRow("Java Developer"), 1));
        });

        doAnswer(invocation -> {
                    String sql = invocation.getArgument(0);
                    RowCallbackHandler handler = invocation.getArgument(1);
                    if (sql.contains("certifications")) {
                        ResultSet rs = mock(ResultSet.class);
                        when(rs.getObject(1, UUID.class)).thenReturn(employeeId);
                        when(rs.getInt(2)).thenReturn(2);
                        handler.processRow(rs);
                        return null;
                    }
                    handler.processRow(
                            activityRow(courseId, true, null, LocalDate.now().minusDays(2)));
                    handler.processRow(
                            activityRow(courseId, true, null, LocalDate.now().minusDays(1)));
                    handler.processRow(activityRow(UUID.randomUUID(), false, new BigDecimal("40"), null));
                    handler.processRow(activityRow(
                            courseId,
                            false,
                            new BigDecimal("50"),
                            LocalDate.now().plusDays(3)));
                    return null;
                })
                .when(jdbc)
                .query(anyString(), any(RowCallbackHandler.class), any(Object[].class));
    }

    @Test
    void coursesAndPeopleMapRows() {
        assertThat(signals.courses()).containsKey(courseId);
        assertThat(signals.people(null)).hasSize(2);
        assertThat(signals.people(employeeId))
                .extracting(SkillSignals.Person::family)
                .contains("engineering", "other");
    }

    @Test
    void learningCreditsCompletedAndPartialCourses() {
        LocalDate ref = LocalDate.now();
        var learning = signals.learning(signals.courses(), null, ref);
        assertThat(learning.get(employeeId).completed).isEqualTo(1);
        assertThat(learning.get(employeeId).certifications).isEqualTo(2);
        assertThat(learning.get(employeeId).hours).isPositive();
        assertThat(learning.get(employeeId).lastActivity).isEqualTo(ref.minusDays(2));

        var one = signals.learning(signals.courses(), employeeId, ref);
        assertThat(one.get(employeeId).points).isNotEmpty();
    }

    private ResultSet courseRow(UUID id, String title, BigDecimal hours) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject(1, UUID.class)).thenReturn(id);
        when(rs.getString(2)).thenReturn("LINKEDIN");
        when(rs.getString(3)).thenReturn(title);
        when(rs.getString(4)).thenReturn("Tech");
        when(rs.getBoolean(5)).thenReturn(true);
        when(rs.getBigDecimal(6)).thenReturn(hours);
        return rs;
    }

    private ResultSet personRow(String jobTitle) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject(1, UUID.class)).thenReturn(employeeId);
        when(rs.getString(2)).thenReturn("Ada Lovelace");
        when(rs.getString(3)).thenReturn(jobTitle);
        when(rs.getString(4)).thenReturn("senior");
        when(rs.getString(5)).thenReturn("Digital");
        when(rs.getObject(6, UUID.class)).thenReturn(null);
        return rs;
    }

    private ResultSet activityRow(UUID course, boolean completed, BigDecimal progress, LocalDate day) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject(1, UUID.class)).thenReturn(employeeId);
        when(rs.getObject(2, UUID.class)).thenReturn(course);
        when(rs.getBoolean(3)).thenReturn(completed);
        when(rs.getBigDecimal(4)).thenReturn(progress);
        when(rs.getDate(5)).thenReturn(day == null ? null : Date.valueOf(day));
        return rs;
    }
}
