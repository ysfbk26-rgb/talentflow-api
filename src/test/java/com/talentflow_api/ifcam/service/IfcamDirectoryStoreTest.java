package com.talentflow_api.ifcam.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class IfcamDirectoryStoreTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final IfcamDirectoryStore store = new IfcamDirectoryStore(jdbc);

    private final UUID snapshotId = UUID.randomUUID();

    @BeforeEach
    void lenientBatch() {
        when(jdbc.batchUpdate(anyString(), any(List.class))).thenReturn(new int[] {1});
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
    }

    @Test
    void createSnapshotInsertsAndTruncatesLongFields() {
        UUID id = store.createSnapshot(
                "GENERATED", "x".repeat(200), LocalDate.of(2026, 1, 15), "y".repeat(600), "actor@test.invalid");

        assertThat(id).isNotNull();
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(anyString(), args.capture());
        assertThat(args.getValue()[2]).asString().hasSize(128);
        assertThat(args.getValue()[4]).asString().hasSize(512);
    }

    @Test
    void truncateShortensOverlongValues() {
        assertThat(IfcamDirectoryStore.truncate("abcdef", 3)).isEqualTo("abc");
        assertThat(IfcamDirectoryStore.truncate(null, 3)).isNull();
    }

    @Test
    void loadMapsRowsThroughRead() throws Exception {
        when(jdbc.query(contains("from ifcam_directory_entries"), any(RowMapper.class), eq(snapshotId)))
                .thenAnswer(invocation -> {
                    @SuppressWarnings("unchecked")
                    RowMapper<IfcamDirectoryStore.StoredRow> mapper = invocation.getArgument(1);
                    ResultSet rs = directoryResultSet("EXT1", "login@x.invalid", "Doe", "Ann");
                    return List.of(mapper.mapRow(rs, 0));
                });

        List<IfcamDirectoryStore.StoredRow> rows = store.load(snapshotId);

        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().values().get("ExternalId")).isEqualTo("EXT1");
        assertThat(rows.getFirst().values().get("Login")).isEqualTo("login@x.invalid");
    }

    @Test
    void readFormatsDatesAndNullsAsEmptyStrings() throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject("id", UUID.class)).thenReturn(UUID.randomUUID());
        when(rs.getInt("insertion_order")).thenReturn(1);
        when(rs.getObject("employee_id", UUID.class)).thenReturn(null);
        for (String col : IfcamDirectoryStore.COLUMNS) {
            if (col.equals("job_started_on")) {
                when(rs.getObject(col, LocalDate.class)).thenReturn(LocalDate.of(2021, 2, 1));
            } else if (col.equals("external_id")) {
                when(rs.getString(col)).thenReturn("I1");
            } else if (col.equals("login")) {
                when(rs.getString(col)).thenReturn("a@b.invalid");
            } else {
                when(rs.getString(col)).thenReturn(null);
            }
        }

        Map<String, String> row = IfcamDirectoryStore.read(rs);

        assertThat(row.get("JobStartedOn#")).isEqualTo("01/02/2021");
        assertThat(row.get("LastName")).isEmpty();
    }

    @Test
    void paramsConvertsDatesCategoryAndOptionalNulls() {
        Map<String, String> row = IfcamFormat.emptyRow();
        row.put("ExternalId", "I1");
        row.put("Login", "a@b.invalid");
        row.put("LastName", "Doe");
        row.put("FirstName", "Ann");
        row.put("Mail", "a@b.invalid");
        row.put("JobStartedOn#", "01/02/2021");
        row.put("Category", "invalid");
        row.put("OptionalField1", "");

        Object[] params = store.params(row);

        assertThat(params).hasSize(IfcamDirectoryStore.COLUMNS.size());
        int jobIdx = IfcamDirectoryStore.COLUMNS.indexOf("job_started_on");
        assertThat(params[jobIdx]).isEqualTo(Date.valueOf(LocalDate.of(2021, 2, 1)));
        int catIdx = IfcamDirectoryStore.COLUMNS.indexOf("category");
        assertThat(params[catIdx]).isNull();
        int optIdx = IfcamDirectoryStore.COLUMNS.indexOf("optional_field_1");
        assertThat(params[optIdx]).isNull();
    }

    @Test
    void insertBuildsBatchArgs() {
        Map<String, String> row = IfcamFormat.emptyRow();
        row.put("ExternalId", "I1");
        row.put("Login", "a@b.invalid");
        row.put("LastName", "Doe");
        row.put("FirstName", "Ann");
        row.put("Mail", "a@b.invalid");
        UUID employeeId = UUID.randomUUID();

        store.insert(snapshotId, List.of(row), List.of(employeeId), "actor");

        verify(jdbc).batchUpdate(contains("insert into ifcam_directory_entries"), any(List.class));
    }

    @Test
    void upsertAllReturnsEmptyWhenInputEmptyOrUnchanged() {
        assertThat(store.upsertAll(snapshotId, List.of(), "actor")).isEmpty();

        Map<String, String> values = baselineRow("SAME", 1);
        stubLoadSnapshot(List.of(stored("SAME", 1, values)));

        assertThat(store.upsertAll(snapshotId, List.of(new IfcamDirectoryStore.RowWrite(1, values)), "actor"))
                .isEmpty();
    }

    @Test
    void upsertAllInsertsNewRow() {
        Map<String, String> values = baselineRow("NEW1", 1);
        stubLoadSnapshot(List.of());

        Set<String> changed =
                store.upsertAll(snapshotId, List.of(new IfcamDirectoryStore.RowWrite(1, values)), "actor");

        assertThat(changed).containsExactly("NEW1");
        verify(jdbc).batchUpdate(contains("insert into ifcam_directory_entries"), any(List.class));
    }

    @Test
    void upsertAllUpdatesChangedRowAndParksContestedOrders() {
        Map<String, String> oldValues = baselineRow("KEEP", 1);
        stubLoadSnapshot(List.of(stored("KEEP", 1, oldValues)));
        Map<String, String> newValues = new LinkedHashMap<>(oldValues);
        newValues.put("PositionTitle", "Lead");
        Map<String, String> newcomer = baselineRow("OTHER", 1);

        Set<String> changed = store.upsertAll(
                snapshotId,
                List.of(new IfcamDirectoryStore.RowWrite(1, newValues), new IfcamDirectoryStore.RowWrite(1, newcomer)),
                "actor");

        assertThat(changed).containsExactlyInAnyOrder("KEEP", "OTHER");
        verify(jdbc)
                .batchUpdate(contains("update ifcam_directory_entries set insertion_order = ? where"), any(List.class));
        verify(jdbc).batchUpdate(contains("insert into ifcam_directory_entries"), any(List.class));
    }

    @Test
    void upsertInsertsWhenMissingAndSkipsIdentical() {
        Map<String, String> row = baselineRow("U1", 2);
        when(jdbc.query(contains("and external_id = ?"), any(RowMapper.class), eq(snapshotId), eq("U1")))
                .thenReturn(List.of());

        assertThat(store.upsert(snapshotId, 2, row, "actor")).isTrue();

        when(jdbc.query(contains("and external_id = ?"), any(RowMapper.class), eq(snapshotId), eq("U1")))
                .thenAnswer(inv -> {
                    @SuppressWarnings("unchecked")
                    RowMapper<Map<String, String>> mapper = inv.getArgument(1);
                    Map<String, String> existing = new LinkedHashMap<>(row);
                    existing.put("__order", "2");
                    return List.of(existing);
                });

        assertThat(store.upsert(snapshotId, 2, row, "actor")).isFalse();

        row.put("Code", "K9");
        assertThat(store.upsert(snapshotId, 2, row, "actor")).isFalse();
    }

    private void stubLoadSnapshot(List<IfcamDirectoryStore.StoredRow> rows) {
        when(jdbc.query(
                        contains("from ifcam_directory_entries where snapshot_id"),
                        any(RowMapper.class),
                        eq(snapshotId)))
                .thenReturn(rows);
    }

    private static IfcamDirectoryStore.StoredRow stored(String ext, int order, Map<String, String> values) {
        return new IfcamDirectoryStore.StoredRow(UUID.randomUUID(), order, null, values);
    }

    private static Map<String, String> baselineRow(String externalId, int orderIgnored) {
        Map<String, String> row = IfcamFormat.emptyRow();
        row.put("ExternalId", externalId);
        row.put("Login", externalId + "@example.invalid");
        row.put("LastName", "Doe");
        row.put("FirstName", "Ann");
        row.put("Mail", externalId + "@example.invalid");
        return row;
    }

    private static ResultSet directoryResultSet(String ext, String login, String last, String first)
            throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject("id", UUID.class)).thenReturn(UUID.randomUUID());
        when(rs.getInt("insertion_order")).thenReturn(1);
        when(rs.getObject("employee_id", UUID.class)).thenReturn(null);
        for (String col : IfcamDirectoryStore.COLUMNS) {
            switch (col) {
                case "external_id" -> when(rs.getString(col)).thenReturn(ext);
                case "login" -> when(rs.getString(col)).thenReturn(login);
                case "last_name" -> when(rs.getString(col)).thenReturn(last);
                case "first_name" -> when(rs.getString(col)).thenReturn(first);
                case "mail" -> when(rs.getString(col)).thenReturn(login);
                default -> when(rs.getString(col)).thenReturn("");
            }
        }
        return rs;
    }
}
