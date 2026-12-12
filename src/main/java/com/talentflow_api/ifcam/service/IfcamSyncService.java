package com.talentflow_api.ifcam.service;

import com.talentflow_api.common.audit.AuditRecord;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.web.PageResponse;
import com.talentflow_api.compliance.service.ComplianceEngineService;
import com.talentflow_api.compliance.service.ComplianceRules;
import com.talentflow_api.compliance.service.PiforRuleMatcher;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.ifcam.service.IfcamDirectoryStore.StoredRow;
import com.talentflow_api.ifcam.service.IfcamDtos.ChangeLineDto;
import com.talentflow_api.ifcam.service.IfcamDtos.ExceptionDto;
import com.talentflow_api.ifcam.service.IfcamDtos.SyncRunDetailDto;
import com.talentflow_api.ifcam.service.IfcamDtos.SyncRunDto;
import com.talentflow_api.organization.service.MovementService;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Full IFCAM directory synchronization (FD 2.3 / 3.5): applies due movements, reconciles every eligible active
 * employee with the previous directory, keeps survivors in insertion order with their immutable ExternalId, appends
 * new joiners sorted by ExternalId, validates the manager graph and stores the 28-column output plus the field-level
 * Change Report. A repeat run against the same baseline reproduces the same comparison.
 */
@Service
public class IfcamSyncService {

    public static final String PRM_EMAIL = "pedro.almeida.luar.00030@example.invalid";
    public static final String PRM_EXTERNAL_ID = "I9000035";

    record Emp(
            UUID id,
            String fullName,
            String type,
            String internalCode,
            String externalCode,
            String emailKlx,
            String email,
            String clientEmail,
            String jobTitle,
            String role,
            LocalDate entry,
            LocalDate internalization,
            LocalDate leave,
            boolean activeFlag,
            String gender,
            LocalDate dob,
            UUID managerId,
            String buName,
            boolean buSupported,
            String structure,
            String ifcamExternalId) {

        String currentEmail() {
            return emailKlx != null ? emailKlx : email != null ? email : clientEmail;
        }

        String currentCode() {
            String preferred = "EXTERNAL".equals(type) ? externalCode : internalCode;
            String other = "EXTERNAL".equals(type) ? internalCode : externalCode;
            return preferred != null && !preferred.isBlank()
                    ? preferred.strip()
                    : other == null || other.isBlank() ? null : other.strip();
        }

        String category() {
            return "EXTERNAL".equals(type) ? "KLx_Ext" : "KLx_Int";
        }
    }

    record Issue(String externalId, UUID employeeId, String code, String message) {}

    private final JdbcTemplate jdbc;
    private final BusinessParameterService parameters;
    private final AuditTrail auditTrail;
    private final MovementService movements;
    private final IfcamDirectoryStore store;

    public IfcamSyncService(
            JdbcTemplate jdbc,
            BusinessParameterService parameters,
            AuditTrail auditTrail,
            MovementService movements,
            IfcamDirectoryStore store) {
        this.jdbc = jdbc;
        this.parameters = parameters;
        this.auditTrail = auditTrail;
        this.movements = movements;
        this.store = store;
    }

    /** Result of the pure reconciliation step. */
    public record Reconciliation(
            List<Map<String, String>> rows,
            List<UUID> employeeIds,
            List<IfcamFormat.Change> changes,
            List<Issue> issues,
            Map<UUID, String> assignedExternalIds) {}

    @Transactional
    public SyncRunDto run(UUID actorUserId, String actorRole, String actorEmail) {
        jdbc.queryForList("select pg_advisory_xact_lock(?)", 3_000_002L);
        movements.applyDue(actorRole);
        LocalDate ref = parameters.referenceDate();
        List<Map<String, Object>> baselines = jdbc.queryForList(
                "select id, label from ifcam_directory_snapshots where kind = 'PREVIOUS_BASELINE' order by generated_at desc, created_at desc limit 1");
        if (baselines.isEmpty()) {
            throw new DomainException(
                    "ifcam-baseline-missing",
                    HttpStatus.CONFLICT,
                    "Import the previous IFCAM directory (PREVIOUS_DIRECTORY) before running a synchronization");
        }
        UUID baselineId = (UUID) baselines.getFirst().get("id");
        String baselineLabel = (String) baselines.getFirst().get("label");
        Instant started = Instant.now();
        List<StoredRow> baseline = store.load(baselineId);
        Reconciliation rec = reconcile(baseline, ref);

        for (Map.Entry<UUID, String> a : rec.assignedExternalIds().entrySet()) {
            jdbc.update(
                    "update employees set ifcam_external_id = ? where id = ? and ifcam_external_id is null",
                    a.getValue(),
                    a.getKey());
        }
        String actor = actorEmail == null ? "system" : actorEmail;
        UUID outputId = store.createSnapshot("GENERATED", "IFCAM sync " + ref, ref, null, actor);
        store.insert(outputId, rec.rows(), rec.employeeIds(), actor);

        UUID runId = UUID.randomUUID();
        Set<String> modifiedIds = new HashSet<>();
        int added = 0;
        int removed = 0;
        int modified = 0;
        for (IfcamFormat.Change c : rec.changes()) {
            switch (c.action()) {
                case "ADDED" -> added++;
                case "REMOVED" -> removed++;
                default -> {
                    modified++;
                    modifiedIds.add(c.externalId());
                }
            }
        }
        int unchanged = rec.rows().size() - added - modifiedIds.size();
        String message = "Reference " + ref + ": " + rec.rows().size() + " rows, " + added + " added, " + removed
                + " removed, " + modified + " modified fields on " + modifiedIds.size() + " records, "
                + rec.issues().size() + " exceptions";
        jdbc.update(
                """
                insert into ifcam_sync_runs (id, reference_date, baseline_snapshot_id, output_snapshot_id, status, actor_user_id,
                    started_at, finished_at, total_rows, added_count, removed_count, modified_count, modified_records,
                    unchanged_count, exception_count, message, created_at, updated_at, created_by, updated_by)
                values (?, ?, ?, ?, 'COMPLETED', ?, ?, now(), ?, ?, ?, ?, ?, ?, ?, ?, now(), now(), ?, ?)
                """,
                runId,
                Date.valueOf(ref),
                baselineId,
                outputId,
                actorUserId,
                Timestamp.from(started),
                rec.rows().size(),
                added,
                removed,
                modified,
                modifiedIds.size(),
                unchanged,
                rec.issues().size(),
                message,
                actor,
                actor);
        List<Object[]> lines = new ArrayList<>();
        for (IfcamFormat.Change c : rec.changes()) {
            lines.add(new Object[] {
                runId, c.externalId(), c.action(), c.field(), cap(c.before()), cap(c.after()), c.sortOrder()
            });
        }
        jdbc.batchUpdate("""
                insert into ifcam_change_lines (id, sync_run_id, external_id, action, field_name, before_value, after_value, sort_order, created_at)
                values (gen_random_uuid(), ?, ?, ?, ?, ?, ?, ?, now())
                """, lines);
        List<Object[]> issues = new ArrayList<>();
        for (Issue i : rec.issues()) {
            issues.add(new Object[] {runId, i.externalId(), i.employeeId(), i.code(), i.message()});
        }
        jdbc.batchUpdate("""
                insert into ifcam_processing_exceptions (id, sync_run_id, external_id, employee_id, exception_code, message, created_at)
                values (gen_random_uuid(), ?, ?, ?, ?, ?, now())
                """, issues);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("referenceDate", ref.toString());
        after.put("baseline", baselineLabel);
        after.put("totalRows", rec.rows().size());
        after.put("added", added);
        after.put("removed", removed);
        after.put("modifiedFields", modified);
        after.put("modifiedRecords", modifiedIds.size());
        after.put("exceptions", rec.issues().size());
        auditTrail.record(new AuditRecord(
                "IFCAM_SYNC_RUN",
                "IFCAM_SYNC_RUN",
                runId.toString(),
                actorRole,
                null,
                after,
                baselineLabel,
                null,
                message));
        return get(runId);
    }

    /** Deterministic reconciliation of the baseline with the current employee state at the reference date. */
    @Transactional(readOnly = true)
    public Reconciliation reconcile(List<StoredRow> baseline, LocalDate ref) {
        Map<UUID, Emp> employees = loadEmployees();
        String defaultLanguage = param("ifcam.default-language", "2");
        String domain = param("ifcam.domain-external-id", "462");
        String prefix = param("ifcam.new-external-id-prefix", "NEW-");
        String profile = param("ifcam.default-profile", "Apprenant");
        PiforRuleMatcher matcher = new PiforRuleMatcher(ComplianceEngineService.loadRules(jdbc));

        Map<String, Set<UUID>> byEmail = new HashMap<>();
        Map<String, UUID> byExternal = new HashMap<>();
        for (Emp e : employees.values()) {
            for (String m : new String[] {e.emailKlx(), e.email(), e.clientEmail()}) {
                if (m != null) {
                    byEmail.computeIfAbsent(m.toLowerCase(Locale.ROOT), k -> new HashSet<>())
                            .add(e.id());
                }
            }
            if (e.ifcamExternalId() != null) {
                byExternal.put(e.ifcamExternalId(), e.id());
            }
        }
        jdbc.query("select lower(email), employee_id from employee_email_aliases", rs -> {
            byEmail.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add(rs.getObject(2, UUID.class));
        });
        Map<String, UUID> movementLinks = new HashMap<>();
        jdbc.query(
                "select employee_external_id_before, employee_id from employee_movements where employee_id is not null and employee_external_id_before is not null",
                rs -> {
                    movementLinks.put(rs.getString(1).strip(), rs.getObject(2, UUID.class));
                });

        List<Issue> issues = new ArrayList<>();
        Map<UUID, String> assigned = new LinkedHashMap<>();
        Set<UUID> linked = new HashSet<>();
        List<Map<String, String>> baseRows = new ArrayList<>();
        List<Map<String, String>> out = new ArrayList<>();
        List<UUID> outEmployees = new ArrayList<>();
        Set<String> baselineIds = new HashSet<>();
        for (StoredRow s : baseline) {
            baseRows.add(s.values());
            baselineIds.add(s.values().get("ExternalId"));
        }

        for (StoredRow s : baseline) {
            Map<String, String> b = s.values();
            String ext = b.get("ExternalId");
            UUID eid = byExternal.get(ext);
            if (eid == null) {
                eid = movementLinks.get(ext);
            }
            if (eid == null) {
                eid = uniqueEmail(byEmail, b.get("Login"));
                if (eid == null) {
                    eid = uniqueEmail(byEmail, b.get("Mail"));
                }
                Emp candidate = eid == null ? null : employees.get(eid);
                if (candidate != null
                        && candidate.ifcamExternalId() != null
                        && !candidate.ifcamExternalId().equals(ext)) {
                    issues.add(new Issue(
                            ext,
                            eid,
                            "IDENTITY_CONFLICT",
                            "Email matches an employee whose ExternalId is " + candidate.ifcamExternalId()));
                    eid = null;
                }
            }
            if (eid != null && !linked.add(eid)) {
                issues.add(new Issue(
                        ext,
                        eid,
                        "DUPLICATE_DIRECTORY_IDENTITY",
                        "Employee already linked to another directory row; row preserved"));
                eid = null;
            }
            Emp e = eid == null ? null : employees.get(eid);
            if (e == null) {
                issues.add(
                        new Issue(
                                ext,
                                null,
                                "ABSENT_FROM_HR",
                                "No current HR person for this directory row and no departure evidence; previous row preserved"));
                out.add(new LinkedHashMap<>(b));
                outEmployees.add(null);
                continue;
            }
            if (e.ifcamExternalId() == null) {
                assigned.put(e.id(), ext);
            }
            if (!ComplianceRules.activeOn(e.activeFlag(), e.entry(), e.leave(), ref)) {
                continue; // departure: reported as Removed by the diff
            }
            if (e.structure() == null) {
                issues.add(new Issue(
                        ext,
                        e.id(),
                        "UNKNOWN_BU",
                        "Primary BU '" + e.buName() + "' has no IFCAM structure; existing row preserved"));
                out.add(new LinkedHashMap<>(b));
                outEmployees.add(e.id());
                continue;
            }
            Map<String, String> row = new LinkedHashMap<>(b);
            fill(row, e, false, matcher, issues, defaultLanguage, domain, profile);
            out.add(row);
            outEmployees.add(e.id());
        }

        Set<String> usedIds = new HashSet<>(baselineIds);
        List<Map<String, String>> additions = new ArrayList<>();
        Map<String, UUID> additionEmployees = new HashMap<>();
        List<Emp> candidates = new ArrayList<>(employees.values());
        candidates.sort(java.util.Comparator.comparing(Emp::fullName).thenComparing(e -> e.id().toString()));
        for (Emp e : candidates) {
            if (linked.contains(e.id()) || !ComplianceRules.activeOn(e.activeFlag(), e.entry(), e.leave(), ref)) {
                continue;
            }
            if (e.structure() == null) {
                issues.add(new Issue(
                        null,
                        e.id(),
                        "QUARANTINED_UNKNOWN_BU",
                        e.currentEmail() + ": primary BU '" + e.buName() + "' unsupported; new record quarantined"));
                continue;
            }
            String code = e.currentCode();
            String ext = e.ifcamExternalId() != null ? e.ifcamExternalId() : code == null ? null : prefix + code;
            if (ext == null) {
                issues.add(new Issue(
                        null,
                        e.id(),
                        "MISSING_CODE",
                        e.currentEmail() + ": no Internal or External KLx code to build an ExternalId"));
                continue;
            }
            if (!usedIds.add(ext)) {
                issues.add(new Issue(
                        ext,
                        e.id(),
                        "EXTERNAL_ID_CONFLICT",
                        e.currentEmail() + ": generated ExternalId already in use; record rejected"));
                continue;
            }
            if (e.ifcamExternalId() == null) {
                assigned.put(e.id(), ext);
            }
            Map<String, String> row = IfcamFormat.emptyRow();
            row.put("ExternalId", ext);
            fill(row, e, true, matcher, issues, defaultLanguage, domain, profile);
            additions.add(row);
            additionEmployees.put(ext, e.id());
        }
        additions.sort(java.util.Comparator.comparing(r -> r.get("ExternalId")));
        for (Map<String, String> r : additions) {
            out.add(r);
            outEmployees.add(additionEmployees.get(r.get("ExternalId")));
        }

        resolveManagers(out, outEmployees, employees, ref, issues);
        List<IfcamFormat.Change> changes = IfcamFormat.diff(baseRows, out);
        return new Reconciliation(out, outEmployees, changes, issues, assigned);
    }

    private void fill(
            Map<String, String> row,
            Emp e,
            boolean isNew,
            PiforRuleMatcher matcher,
            List<Issue> issues,
            String defaultLanguage,
            String domain,
            String profile) {
        String email = e.currentEmail();
        if (email != null) {
            row.put("Login", email);
            row.put("Mail", email);
        }
        String[] name = IfcamFormat.splitName(e.fullName());
        if (!name[0].isEmpty()) {
            row.put("FirstName", name[0]);
            row.put("LastName", name[1]);
        }
        row.put("Structures.Structure.ExternalId", e.structure());
        if (isNew) {
            row.put("Import_DomainExternalId", domain);
            String g = e.gender() == null ? "" : e.gender().equals("FEMALE") ? "2" : "1";
            row.put("Prefix", g);
            row.put("Gender", g);
            row.put("BornOn", IfcamFormat.formatDate(e.dob()));
            row.put("OptionalEnumField4#", "1");
        }
        if (IfcamFormat.clean(row.get("Import_CodeProfils")).isEmpty()) {
            row.put("Import_CodeProfils", profile);
        }
        if (e.jobTitle() != null && !e.jobTitle().isBlank()) {
            row.put("PositionTitle", e.jobTitle().strip());
        }
        LocalDate started = e.internalization() != null ? e.internalization() : e.entry();
        if (started != null) {
            row.put("JobStartedOn#", IfcamFormat.formatDate(started));
        }
        row.put("Category", e.category());
        String code = e.currentCode();
        if (code != null) {
            row.put("Code", code);
        }
        row.put("PasswordClear!", "");
        row.put("Language!", IfcamFormat.normalizeLanguage(row.get("Language!"), defaultLanguage));
        Optional<PiforRuleMatcher.Rule> rule = matcher.match(e.category(), e.buName(), e.role());
        if (rule.isPresent()) {
            row.put("OptionalField4#", String.join("|", rule.get().normalizedCodes()));
        } else {
            row.put("OptionalField4#", "");
            issues.add(new Issue(
                    row.get("ExternalId"),
                    e.id(),
                    "NO_PIFOR_RULE",
                    "No PIFOR applicability rule matched; empty PIFOR list"));
        }
        row.put("OptionalField5", "");
        row.put("ImportName", IfcamFormat.IMPORT_NAME);
    }

    private void resolveManagers(
            List<Map<String, String>> out,
            List<UUID> outEmployees,
            Map<UUID, Emp> employees,
            LocalDate ref,
            List<Issue> issues) {
        Map<UUID, String> extByEmployee = new HashMap<>();
        Set<String> exported = new HashSet<>();
        for (int i = 0; i < out.size(); i++) {
            exported.add(out.get(i).get("ExternalId"));
            if (outEmployees.get(i) != null) {
                extByEmployee.putIfAbsent(outEmployees.get(i), out.get(i).get("ExternalId"));
            }
        }
        for (int i = 0; i < out.size(); i++) {
            Map<String, String> row = out.get(i);
            String ext = row.get("ExternalId");
            Emp e = outEmployees.get(i) == null ? null : employees.get(outEmployees.get(i));
            boolean preserved = e == null || e.structure() == null;
            if (preserved) {
                String current = IfcamFormat.clean(row.get("ManagerExternalId#"));
                if (!current.isEmpty() && (!exported.contains(current) || current.equals(ext))) {
                    row.put("ManagerExternalId#", "");
                    issues.add(new Issue(
                            ext,
                            null,
                            "MANAGER_REFERENCE_CLEARED",
                            "Manager " + current + " is not in the final export"));
                }
                continue;
            }
            String manager = null;
            Emp m = e.managerId() == null ? null : employees.get(e.managerId());
            if (m != null
                    && ComplianceRules.activeOn(m.activeFlag(), m.entry(), m.leave(), ref)
                    && extByEmployee.containsKey(m.id())
                    && !m.id().equals(e.id())) {
                manager = extByEmployee.get(m.id());
            }
            if (manager == null) {
                if (exported.contains(PRM_EXTERNAL_ID) && !PRM_EXTERNAL_ID.equals(ext)) {
                    manager = PRM_EXTERNAL_ID;
                    issues.add(new Issue(
                            ext,
                            e.id(),
                            "MANAGER_PRM_FALLBACK",
                            "HR manager has no usable directory identity; PRM fallback " + PRM_EXTERNAL_ID + " used"));
                } else {
                    issues.add(new Issue(
                            ext, e.id(), "MANAGER_MISSING", "No usable manager or PRM fallback; manager left blank"));
                }
            }
            row.put("ManagerExternalId#", manager == null ? "" : manager);
        }
        Map<String, Integer> position = new HashMap<>();
        for (int i = 0; i < out.size(); i++) {
            position.put(out.get(i).get("ExternalId"), i);
        }
        boolean found = true;
        while (found) {
            found = false;
            for (int i = 0; i < out.size() && !found; i++) {
                List<String> path = new ArrayList<>();
                String cur = out.get(i).get("ExternalId");
                while (cur != null && !cur.isEmpty() && !path.contains(cur)) {
                    path.add(cur);
                    Integer p = position.get(cur);
                    cur = p == null ? null : IfcamFormat.clean(out.get(p).get("ManagerExternalId#"));
                }
                if (cur != null && !cur.isEmpty() && path.contains(cur)) {
                    List<String> cycle = path.subList(path.indexOf(cur), path.size());
                    String earliest = cycle.stream()
                            .min(java.util.Comparator.comparing(position::get))
                            .orElseThrow();
                    out.get(position.get(earliest)).put("ManagerExternalId#", "");
                    issues.add(new Issue(
                            earliest,
                            null,
                            "MANAGER_CYCLE",
                            "Manager cycle " + String.join(" -> ", cycle) + " broken at the earliest output row"));
                    found = true;
                }
            }
        }
    }

    private static UUID uniqueEmail(Map<String, Set<UUID>> byEmail, String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        Set<UUID> ids = byEmail.get(email.strip().toLowerCase(Locale.ROOT));
        return ids != null && ids.size() == 1 ? ids.iterator().next() : null;
    }

    private Map<UUID, Emp> loadEmployees() {
        Map<UUID, Emp> map = new LinkedHashMap<>();
        jdbc.query("""
                select e.id, e.full_name, e.employee_type, e.internal_klx_code, e.external_klx_code, e.email_klx, e.email,
                       e.client_email, e.job_title, e.hr_role, e.entry_date, e.internalization_date, e.leave_date, e.active,
                       e.gender, e.date_of_birth, e.manager_id, bu.canonical_name, bu.supported, bu.ifcam_structure_external_id,
                       e.ifcam_external_id
                from employees e left join business_units bu on bu.id = e.primary_business_unit_id
                """, rs -> {
            boolean supported = rs.getObject("supported") != null && rs.getBoolean("supported");
            UUID id = rs.getObject("id", UUID.class);
            map.put(
                    id,
                    new Emp(
                            id,
                            rs.getString("full_name"),
                            rs.getString("employee_type"),
                            rs.getString("internal_klx_code"),
                            rs.getString("external_klx_code"),
                            rs.getString("email_klx"),
                            rs.getString("email"),
                            rs.getString("client_email"),
                            rs.getString("job_title"),
                            rs.getString("hr_role"),
                            rs.getObject("entry_date", LocalDate.class),
                            rs.getObject("internalization_date", LocalDate.class),
                            rs.getObject("leave_date", LocalDate.class),
                            rs.getBoolean("active"),
                            rs.getString("gender"),
                            rs.getObject("date_of_birth", LocalDate.class),
                            rs.getObject("manager_id", UUID.class),
                            rs.getString("canonical_name"),
                            supported,
                            supported ? rs.getString("ifcam_structure_external_id") : null,
                            rs.getString("ifcam_external_id")));
        });
        return map;
    }

    private String param(String key, String fallback) {
        List<String> v =
                jdbc.queryForList("select param_value from business_parameters where param_key = ?", String.class, key);
        return v.isEmpty() || v.getFirst() == null || v.getFirst().isBlank()
                ? fallback
                : v.getFirst().strip();
    }

    private static String cap(String v) {
        return v == null || v.length() <= 4000 ? v : v.substring(0, 4000);
    }

    // ---------------------------------------------------------------- queries

    private static final String RUN_SELECT = """
            select r.id, r.reference_date, r.status, r.baseline_snapshot_id, b.label, r.output_snapshot_id, u.email,
                   r.started_at, r.finished_at, r.total_rows, r.added_count, r.removed_count, r.modified_count,
                   r.modified_records, r.unchanged_count, r.exception_count, r.message
            from ifcam_sync_runs r
            join ifcam_directory_snapshots b on b.id = r.baseline_snapshot_id
            left join app_users u on u.id = r.actor_user_id
            """;

    private SyncRunDto mapRun(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new SyncRunDto(
                rs.getObject(1, UUID.class),
                rs.getObject(2, LocalDate.class),
                rs.getString(3),
                rs.getObject(4, UUID.class),
                rs.getString(5),
                rs.getObject(6, UUID.class),
                rs.getString(7),
                rs.getTimestamp(8).toInstant(),
                rs.getTimestamp(9) == null ? null : rs.getTimestamp(9).toInstant(),
                rs.getInt(10),
                rs.getInt(11),
                rs.getInt(12),
                rs.getInt(13),
                rs.getInt(14),
                rs.getInt(15),
                rs.getInt(16),
                rs.getString(17));
    }

    @Transactional(readOnly = true)
    public PageResponse<SyncRunDto> list(int page, int size) {
        long total = jdbc.queryForObject("select count(*) from ifcam_sync_runs", Long.class);
        List<SyncRunDto> rows = jdbc.query(
                RUN_SELECT + " order by r.started_at desc, r.id limit ? offset ?",
                (rs, i) -> mapRun(rs),
                size,
                (long) page * size);
        return new PageResponse<>(rows, page, size, total, (int) Math.ceil(total / (double) size));
    }

    @Transactional(readOnly = true)
    public SyncRunDto get(UUID id) {
        List<SyncRunDto> rows = jdbc.query(RUN_SELECT + " where r.id = ?", (rs, i) -> mapRun(rs), id);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("IFCAM sync run", id);
        }
        return rows.getFirst();
    }

    @Transactional(readOnly = true)
    public Optional<SyncRunDto> latest() {
        return jdbc.query(RUN_SELECT + " order by r.started_at desc limit 1", (rs, i) -> mapRun(rs)).stream()
                .findFirst();
    }

    @Transactional(readOnly = true)
    public SyncRunDetailDto detail(UUID id) {
        SyncRunDto run = get(id);
        Map<String, Long> byField = new LinkedHashMap<>();
        jdbc.query(
                "select case when action = 'MODIFIED' then field_name else action end k, count(*) from ifcam_change_lines where sync_run_id = ? group by 1 order by 2 desc, 1",
                rs -> {
                    byField.put(rs.getString(1), rs.getLong(2));
                },
                id);
        Map<String, Long> byCode = new LinkedHashMap<>();
        jdbc.query(
                "select exception_code, count(*) from ifcam_processing_exceptions where sync_run_id = ? group by 1 order by 2 desc, 1",
                rs -> {
                    byCode.put(rs.getString(1), rs.getLong(2));
                },
                id);
        List<ExceptionDto> exceptions = exceptions(id, 500);
        return new SyncRunDetailDto(run, byField, byCode, exceptions, IfcamFormat.HEADERS);
    }

    @Transactional(readOnly = true)
    public List<ExceptionDto> exceptions(UUID runId, int limit) {
        return jdbc.query(
                "select id, external_id, employee_id, exception_code, message from ifcam_processing_exceptions where sync_run_id = ? order by exception_code, external_id nulls last, message limit ?",
                (rs, i) -> new ExceptionDto(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        rs.getObject(3, UUID.class),
                        rs.getString(4),
                        rs.getString(5)),
                runId,
                limit);
    }

    @Transactional(readOnly = true)
    public PageResponse<ChangeLineDto> changes(
            UUID runId, String action, String field, String search, int page, int size) {
        get(runId);
        StringBuilder where = new StringBuilder(" where sync_run_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(runId);
        if (action != null && !action.isBlank()) {
            where.append(" and action = ?");
            args.add(action.strip().toUpperCase(Locale.ROOT));
        }
        if (field != null && !field.isBlank()) {
            where.append(" and field_name = ?");
            args.add(field.strip());
        }
        if (search != null && !search.isBlank()) {
            where.append(" and (external_id ilike ? or before_value ilike ? or after_value ilike ?)");
            String like = "%" + search.strip() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
        }
        long total = jdbc.queryForObject("select count(*) from ifcam_change_lines" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<ChangeLineDto> rows = jdbc.query(
                "select id, external_id, action, field_name, before_value, after_value, sort_order from ifcam_change_lines"
                        + where + " order by sort_order limit ? offset ?",
                (rs, i) -> new ChangeLineDto(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getString(6),
                        rs.getInt(7)),
                pageArgs.toArray());
        return new PageResponse<>(rows, page, size, total, (int) Math.ceil(total / (double) size));
    }

    @Transactional(readOnly = true)
    public byte[] directoryCsv(UUID runId) {
        SyncRunDto run = get(runId);
        List<Map<String, String>> rows = store.load(run.outputSnapshotId()).stream()
                .map(StoredRow::values)
                .toList();
        return IfcamFormat.directoryCsv(rows);
    }

    @Transactional(readOnly = true)
    public byte[] changeReportCsv(UUID runId) {
        get(runId);
        List<IfcamFormat.Change> changes = jdbc.query(
                "select external_id, action, field_name, before_value, after_value, sort_order from ifcam_change_lines where sync_run_id = ? order by sort_order",
                (rs, i) -> new IfcamFormat.Change(
                        rs.getString(1),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getInt(6)),
                runId);
        return IfcamFormat.changeReportCsv(changes);
    }
}
