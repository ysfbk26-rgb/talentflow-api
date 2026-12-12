package com.talentflow_api.ifcam.service;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** JDBC persistence of canonical 28-column rows in ifcam_directory_entries (bulk friendly). */
@Component
public class IfcamDirectoryStore {

    /** Database column for each canonical header, in header order. */
    public static final List<String> COLUMNS = List.of(
            "external_id",
            "login",
            "last_name",
            "first_name",
            "mail",
            "import_domain_external_id",
            "structure_external_id",
            "import_code_profils",
            "prefix",
            "position_title",
            "job_started_on",
            "category",
            "manager_external_id",
            "code",
            "password_clear",
            "gender",
            "born_on",
            "domain_started_on",
            "started_on",
            "finished_on",
            "language_code",
            "optional_field_1",
            "optional_field_2",
            "optional_field_3",
            "optional_field_4",
            "optional_enum_field_4",
            "optional_field_5",
            "import_name");

    private static final java.util.Set<String> NOT_NULL = java.util.Set.of("login", "last_name", "first_name", "mail");

    public record StoredRow(UUID entryId, int insertionOrder, UUID employeeId, Map<String, String> values) {}

    private final JdbcTemplate jdbc;

    public IfcamDirectoryStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public UUID createSnapshot(String kind, String label, LocalDate referenceDate, String sourceFile, String actor) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                insert into ifcam_directory_snapshots (id, kind, label, reference_date, source_file, generated_at,
                    created_at, updated_at, created_by, updated_by)
                values (?, ?, ?, ?, ?, now(), now(), now(), ?, ?)
                """,
                id,
                kind,
                truncate(label, 128),
                referenceDate == null ? null : Date.valueOf(referenceDate),
                truncate(sourceFile, 512),
                actor,
                actor);
        return id;
    }

    public List<StoredRow> load(UUID snapshotId) {
        return jdbc.query(
                "select id, insertion_order, employee_id, " + String.join(", ", COLUMNS)
                        + " from ifcam_directory_entries where snapshot_id = ? order by insertion_order",
                (rs, i) -> new StoredRow(
                        rs.getObject("id", UUID.class),
                        rs.getInt("insertion_order"),
                        rs.getObject("employee_id", UUID.class),
                        read(rs)),
                snapshotId);
    }

    public static Map<String, String> read(ResultSet rs) throws SQLException {
        Map<String, String> row = IfcamFormat.emptyRow();
        for (int i = 0; i < COLUMNS.size(); i++) {
            String header = IfcamFormat.HEADERS.get(i);
            String col = COLUMNS.get(i);
            if (IfcamFormat.DATE_FIELDS.contains(header)) {
                row.put(header, IfcamFormat.formatDate(rs.getObject(col, LocalDate.class)));
            } else {
                String v = rs.getString(col);
                row.put(header, v == null ? "" : v);
            }
        }
        return row;
    }

    public Object[] params(Map<String, String> row) {
        Object[] out = new Object[COLUMNS.size()];
        for (int i = 0; i < COLUMNS.size(); i++) {
            String header = IfcamFormat.HEADERS.get(i);
            String v = IfcamFormat.clean(row.get(header));
            if (IfcamFormat.DATE_FIELDS.contains(header)) {
                LocalDate d = IfcamFormat.parseDate(v);
                out[i] = d == null ? null : Date.valueOf(d);
            } else if (header.equals("Category")) {
                out[i] = "KLx_Int".equals(v) || "KLx_Ext".equals(v) ? v : null;
            } else if (v.isEmpty() && !NOT_NULL.contains(COLUMNS.get(i))) {
                out[i] = null;
            } else {
                out[i] = v;
            }
        }
        return out;
    }

    public void insert(UUID snapshotId, List<Map<String, String>> rows, List<UUID> employeeIds, String actor) {
        String sql = "insert into ifcam_directory_entries (id, snapshot_id, insertion_order, employee_id, "
                + String.join(", ", COLUMNS)
                + ", created_at, updated_at, created_by, updated_by) values (gen_random_uuid(), ?, ?, ?, "
                + "?, ".repeat(COLUMNS.size()) + "now(), now(), ?, ?)";
        List<Object[]> batch = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Object[] p = params(rows.get(i));
            Object[] all = new Object[p.length + 5];
            all[0] = snapshotId;
            all[1] = i + 1;
            all[2] = employeeIds.get(i);
            System.arraycopy(p, 0, all, 3, p.length);
            all[p.length + 3] = actor;
            all[p.length + 4] = actor;
            batch.add(all);
        }
        jdbc.batchUpdate(sql, batch);
    }

    /** Insert or update one baseline row; returns true when the stored values changed. */
    public boolean upsert(UUID snapshotId, int insertionOrder, Map<String, String> row, String actor) {
        String externalId = row.get("ExternalId");
        List<Map<String, String>> existing = jdbc.query(
                "select insertion_order, " + String.join(", ", COLUMNS)
                        + " from ifcam_directory_entries where snapshot_id = ? and external_id = ?",
                (rs, i) -> {
                    Map<String, String> m = read(rs);
                    m.put("__order", String.valueOf(rs.getInt("insertion_order")));
                    return m;
                },
                snapshotId,
                externalId);
        Object[] p = params(row);
        if (existing.isEmpty()) {
            Object[] all = new Object[p.length + 4];
            all[0] = snapshotId;
            all[1] = insertionOrder;
            System.arraycopy(p, 0, all, 2, p.length);
            all[p.length + 2] = actor;
            all[p.length + 3] = actor;
            jdbc.update(
                    "insert into ifcam_directory_entries (id, snapshot_id, insertion_order, "
                            + String.join(", ", COLUMNS)
                            + ", created_at, updated_at, created_by, updated_by) values (gen_random_uuid(), ?, ?, "
                            + "?, ".repeat(COLUMNS.size()) + "now(), now(), ?, ?)",
                    all);
            return true;
        }
        Map<String, String> old = existing.getFirst();
        boolean same = String.valueOf(insertionOrder).equals(old.get("__order"));
        for (String h : IfcamFormat.HEADERS) {
            same &= IfcamFormat.clean(old.get(h)).equals(IfcamFormat.clean(row.get(h)));
        }
        if (same) {
            return false;
        }
        StringBuilder set = new StringBuilder("insertion_order = ?");
        COLUMNS.forEach(c -> set.append(", ").append(c).append(" = ?"));
        Object[] all = new Object[p.length + 4];
        all[0] = insertionOrder;
        System.arraycopy(p, 0, all, 1, p.length);
        all[p.length + 1] = actor;
        all[p.length + 2] = snapshotId;
        all[p.length + 3] = externalId;
        jdbc.update(
                "update ifcam_directory_entries set " + set
                        + ", updated_at = now(), updated_by = ? where snapshot_id = ? and external_id = ?",
                all);
        return true;
    }

    static String truncate(String v, int max) {
        return v == null || v.length() <= max ? v : v.substring(0, max);
    }
}
