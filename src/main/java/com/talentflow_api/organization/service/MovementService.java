package com.talentflow_api.organization.service;

import com.talentflow_api.common.audit.AuditRecord;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.text.Emails;
import com.talentflow_api.compliance.service.ComplianceEngineService;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.organization.domain.BusinessUnit;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.domain.EmployeeMovement;
import com.talentflow_api.organization.domain.EmployeeType;
import com.talentflow_api.organization.domain.Gender;
import com.talentflow_api.organization.domain.MovementScenario;
import com.talentflow_api.organization.repository.EmployeeMovementRepository;
import com.talentflow_api.organization.repository.EmployeeRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Applies the supplied employee movements (M000-M008) to the current HR state exactly once per MovementID when
 * EffectiveDate is on or before the reference date. Internalization keeps the immutable IFCAM ExternalId; every
 * application is audited and triggers a compliance recalculation.
 */
@Service
public class MovementService {

    public record MovementDto(
            UUID id,
            String movementId,
            String scenario,
            LocalDate effectiveDate,
            String status,
            boolean due,
            UUID employeeId,
            String employeeName,
            String employeeEmailBefore,
            String externalIdBefore,
            String currentExternalId,
            String beforeJson,
            String afterJson,
            Instant processedAt,
            String message,
            String provenance) {}

    public record ApplyResult(
            LocalDate referenceDate,
            int applied,
            int alreadyApplied,
            int notDue,
            int failed,
            boolean complianceRecalculated,
            List<MovementDto> movements) {}

    private final EmployeeMovementRepository movements;
    private final EmployeeRepository employees;
    private final BusinessUnitResolver businessUnits;
    private final EmployeeIdentityResolver identities;
    private final BusinessParameterService parameters;
    private final AuditTrail auditTrail;
    private final ComplianceEngineService engine;
    private final ObjectMapper mapper;
    private final JdbcTemplate jdbc;

    public MovementService(
            EmployeeMovementRepository movements,
            EmployeeRepository employees,
            BusinessUnitResolver businessUnits,
            EmployeeIdentityResolver identities,
            BusinessParameterService parameters,
            AuditTrail auditTrail,
            ComplianceEngineService engine,
            ObjectMapper mapper,
            JdbcTemplate jdbc) {
        this.movements = movements;
        this.employees = employees;
        this.businessUnits = businessUnits;
        this.identities = identities;
        this.parameters = parameters;
        this.auditTrail = auditTrail;
        this.engine = engine;
        this.mapper = mapper;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<MovementDto> list() {
        LocalDate ref = parameters.referenceDate();
        return sorted().stream().map(m -> toDto(m, ref)).toList();
    }

    private List<EmployeeMovement> sorted() {
        List<EmployeeMovement> all = new ArrayList<>(movements.findAll());
        all.sort(Comparator.comparing(EmployeeMovement::getEffectiveDate)
                .thenComparing(EmployeeMovement::getMovementCode));
        return all;
    }

    @Transactional
    public ApplyResult applyDue(String actorRole) {
        jdbc.queryForList("select pg_advisory_xact_lock(?)", 3_000_003L);
        LocalDate ref = parameters.referenceDate();
        int applied = 0;
        int already = 0;
        int notDue = 0;
        int failed = 0;
        List<MovementDto> touched = new ArrayList<>();
        for (EmployeeMovement m : sorted()) {
            if (m.getProcessedAt() != null) {
                already++;
                continue;
            }
            if (m.getEffectiveDate().isAfter(ref)) {
                notDue++;
                continue;
            }
            if (apply(m, actorRole)) {
                applied++;
            } else {
                failed++;
            }
            touched.add(toDto(m, ref));
        }
        boolean recalculated = false;
        if (applied > 0) {
            employees.flush();
            movements.flush();
            engine.recompute(actorRole);
            recalculated = true;
        }
        return new ApplyResult(ref, applied, already, notDue, failed, recalculated, touched);
    }

    /**
     * Re-asserts the after-state of already processed movements (for example after a newer import of the
     * pre-movement HR register). It never re-processes a movement and creates no per-movement audit noise.
     */
    @Transactional
    public int reassertProcessed() {
        int changed = 0;
        for (EmployeeMovement m : sorted()) {
            if (m.getProcessedAt() == null || m.getEmployee() == null) {
                continue;
            }
            Employee e = m.getEmployee();
            Map<String, Object> after = parse(m.getAfterState());
            Map<String, Object> before = snapshot(e, after);
            List<String> notes = new ArrayList<>();
            applyAttributes(e, after, notes);
            if (!before.equals(snapshot(e, after))) {
                employees.save(e);
                changed++;
            }
        }
        if (changed > 0) {
            employees.flush();
            auditTrail.record(new AuditRecord(
                    "MOVEMENTS_REASSERTED",
                    "EMPLOYEE_MOVEMENT",
                    null,
                    null,
                    null,
                    Map.of("employeesRestored", changed),
                    null,
                    null,
                    "Processed movement after-states re-asserted after an HR register import"));
        }
        return changed;
    }

    /**
     * Overlays the after-state of movements already processed for this employee onto an in-memory entity, so a
     * re-import of the pre-movement HR register keeps the applied movements (no audit, no save).
     */
    /** Processed movements, loaded once so an HR import can overlay every employee without re-reading the table. */
    @Transactional(readOnly = true)
    public List<EmployeeMovement> processedForOverlay() {
        return sorted().stream()
                .filter(movement -> movement.getProcessedAt() != null && movement.getEmployee() != null)
                .toList();
    }

    @Transactional(readOnly = true)
    public void overlayProcessed(Employee e) {
        overlayProcessed(e, processedForOverlay());
    }

    public void overlayProcessed(Employee e, List<EmployeeMovement> processed) {
        if (e.getId() == null) {
            return;
        }
        for (EmployeeMovement m : processed) {
            if (!e.getId().equals(m.getEmployee().getId())) {
                continue;
            }
            applyAttributes(e, parse(m.getAfterState()), new ArrayList<>());
            if (m.getScenario() == MovementScenario.INTERNALIZATION) {
                e.setEmployeeType(EmployeeType.INTERNAL);
            }
            if (m.getScenario() == MovementScenario.DEPARTURE) {
                e.setActive(false);
                if (e.getLeaveDate() == null) {
                    e.setLeaveDate(m.getEffectiveDate());
                }
            }
        }
    }

    /** Business fingerprint of the HR attributes an import or movement can change. */
    public static String fingerprint(Employee e) {
        return String.join(
                "|",
                String.valueOf(e.getFullName()),
                String.valueOf(e.getShortName()),
                String.valueOf(e.getEmployeeType()),
                String.valueOf(e.getInternalKlxCode()),
                String.valueOf(e.getExternalKlxCode()),
                String.valueOf(e.getOrganization()),
                String.valueOf(e.getTeamName()),
                String.valueOf(e.getOtherTeam()),
                String.valueOf(e.getEmail()),
                String.valueOf(e.getEmailKlx()),
                String.valueOf(e.getClientEmail()),
                String.valueOf(e.getProfile()),
                String.valueOf(e.getSeniority()),
                String.valueOf(e.getEntryDate()),
                String.valueOf(e.getInternalizationDate()),
                String.valueOf(e.getLeaveDate()),
                String.valueOf(e.getWindowsAccount()),
                String.valueOf(e.getHrRole()),
                String.valueOf(e.getManagerEmail()),
                String.valueOf(e.getFrenchSpeaker()),
                String.valueOf(e.getEnglishSpeaker()),
                String.valueOf(e.getPortugueseSpeaker()),
                String.valueOf(e.getDateOfBirth()),
                String.valueOf(e.getGender()),
                String.valueOf(e.getNationality()),
                String.valueOf(e.getHardSkills()),
                String.valueOf(e.getSoftSkills()),
                String.valueOf(e.getJobTitle()),
                String.valueOf(e.getCommentary()),
                String.valueOf(e.isActive()),
                String.valueOf(e.isInvited()),
                e.getPrimaryBusinessUnit() == null
                        ? "null"
                        : String.valueOf(e.getPrimaryBusinessUnit().getId()));
    }

    private boolean apply(EmployeeMovement m, String actorRole) {
        Map<String, Object> after = parse(m.getAfterState());
        Map<String, Object> beforeJson = parse(m.getBeforeState());
        List<String> notes = new ArrayList<>();
        Employee e = resolveTarget(m, after, notes);
        if (e == null) {
            m.setProcessMessage(trim("FAILED: " + String.join("; ", notes)));
            movements.save(m);
            return false;
        }
        Map<String, Object> before = snapshot(e, after);
        for (Map.Entry<String, Object> b : beforeJson.entrySet()) {
            Object current = before.get(b.getKey());
            if (before.containsKey(b.getKey()) && !looselyEqual(current, b.getValue())) {
                notes.add("before-state drift on '" + b.getKey() + "' (expected " + b.getValue() + ", found " + current
                        + ")");
            }
        }
        if (m.getEmployeeExternalIdBefore() != null) {
            String ext = m.getEmployeeExternalIdBefore().strip();
            if (e.getIfcamExternalId() == null) {
                Long used = jdbc.queryForObject(
                        "select count(*) from employees where ifcam_external_id = ? and id <> ?",
                        Long.class,
                        ext,
                        e.getId() == null ? UUID.randomUUID() : e.getId());
                if (used == 0) {
                    e.setIfcamExternalId(ext);
                } else {
                    notes.add("ExternalId " + ext + " already belongs to another employee");
                }
            } else if (!e.getIfcamExternalId().equals(ext)) {
                notes.add("ExternalId kept as " + e.getIfcamExternalId() + " (movement referenced " + ext + ")");
            }
        }
        String oldEmail = m.getEmployeeEmailBefore();
        applyAttributes(e, after, notes);
        if (m.getScenario() == MovementScenario.INTERNALIZATION) {
            e.setEmployeeType(EmployeeType.INTERNAL);
            if (e.getInternalizationDate() == null) {
                e.setInternalizationDate(m.getEffectiveDate());
            }
        }
        if (m.getScenario() == MovementScenario.DEPARTURE) {
            e.setActive(false);
            if (e.getLeaveDate() == null) {
                e.setLeaveDate(m.getEffectiveDate());
            }
        }
        Employee saved = employees.saveAndFlush(e);
        if (oldEmail != null && !oldEmail.equalsIgnoreCase(String.valueOf(saved.getEmailKlx()))) {
            jdbc.update("""
                    insert into employee_email_aliases (id, employee_id, email, source, created_at, updated_at, created_by, updated_by)
                    select gen_random_uuid(), ?, ?, 'MOVEMENT', now(), now(), 'movement', 'movement'
                    where not exists (select 1 from employee_email_aliases where employee_id = ? and lower(email) = ?)
                    """, saved.getId(), oldEmail, saved.getId(), oldEmail.toLowerCase(Locale.ROOT));
        }
        m.setEmployee(saved);
        m.setProcessedAt(Instant.now());
        m.setProcessMessage(trim(notes.isEmpty() ? "Applied" : "Applied; " + String.join("; ", notes)));
        movements.save(m);
        Map<String, Object> afterSnapshot = snapshot(saved, after);
        afterSnapshot.put("ifcamExternalId", saved.getIfcamExternalId());
        before.put("ifcamExternalId", m.getEmployeeExternalIdBefore());
        auditTrail.record(new AuditRecord(
                "MOVEMENT_APPLIED",
                "EMPLOYEE_MOVEMENT",
                m.getMovementCode(),
                actorRole,
                before,
                afterSnapshot,
                m.getProvenance(),
                null,
                m.getScenario() + " applied to " + saved.getPersonReference() + " effective " + m.getEffectiveDate()));
        return true;
    }

    private Employee resolveTarget(EmployeeMovement m, Map<String, Object> after, List<String> notes) {
        if (m.getEmployee() != null) {
            return m.getEmployee();
        }
        if (m.getScenario() == MovementScenario.NEW_JOINER) {
            String ref = Emails.normalizeOrNull(str(after.get("Email K Lx")));
            if (ref == null) {
                ref = Emails.normalizeOrNull(str(after.get("Email")));
            }
            if (ref == null || after.get("Full Name") == null) {
                notes.add("new joiner needs Full Name and an email");
                return null;
            }
            Employee existing = employees.findByPersonReference(ref).orElse(null);
            if (existing != null) {
                return existing;
            }
            Employee e = new Employee();
            e.setPersonReference(ref);
            e.setEmployeeType(EmployeeType.INTERNAL);
            e.setActive(true);
            e.setProvenance(trim250(m.getProvenance()));
            return e;
        }
        if (m.getEmployeeEmailBefore() != null) {
            Employee e = identities.findUnique(m.getEmployeeEmailBefore()).orElse(null);
            if (e != null) {
                return e;
            }
        }
        if (m.getEmployeeExternalIdBefore() != null) {
            List<UUID> ids = jdbc.queryForList(
                    "select id from employees where ifcam_external_id = ?",
                    UUID.class,
                    m.getEmployeeExternalIdBefore());
            if (ids.size() == 1) {
                return employees.findById(ids.getFirst()).orElse(null);
            }
        }
        notes.add("employee " + m.getEmployeeEmailBefore() + " / " + m.getEmployeeExternalIdBefore() + " not found");
        return null;
    }

    private void applyAttributes(Employee e, Map<String, Object> after, List<String> notes) {
        for (Map.Entry<String, Object> a : after.entrySet()) {
            String v = str(a.getValue());
            switch (a.getKey()) {
                case "Full Name" -> {
                    if (v != null) {
                        e.setFullName(v);
                    }
                }
                case "Short Name" -> e.setShortName(v);
                case "Employee Type" -> {
                    if (v != null) {
                        e.setEmployeeType(
                                v.equalsIgnoreCase("external") ? EmployeeType.EXTERNAL : EmployeeType.INTERNAL);
                    }
                }
                case "Internal KLx" -> e.setInternalKlxCode(v);
                case "External KLx" -> e.setExternalKlxCode(v);
                case "Organization" -> e.setOrganization(v);
                case "Team" -> e.setTeamName(v);
                case "Email K Lx" -> e.setEmailKlx(Emails.normalizeOrNull(v));
                case "Email" -> e.setEmail(Emails.normalizeOrNull(v));
                case "Client Email" -> e.setClientEmail(Emails.normalizeOrNull(v));
                case "Job Title" -> e.setJobTitle(v);
                case "Role" -> e.setHrRole(v);
                case "Entry Date" -> e.setEntryDate(date(v));
                case "Internalization Date" -> e.setInternalizationDate(date(v));
                case "Leave Date" -> e.setLeaveDate(date(v));
                case "Date Of Birth" -> e.setDateOfBirth(date(v));
                case "Is Active" -> e.setActive(v != null && Boolean.parseBoolean(v));
                case "Gender" ->
                    e.setGender(v == null ? null : v.equalsIgnoreCase("female") ? Gender.FEMALE : Gender.MALE);
                case "Business Unit" -> {
                    List<String> names = BusinessUnitResolver.splitNames(v);
                    BusinessUnit bu = names.isEmpty()
                            ? null
                            : businessUnits.resolve(names.getFirst()).orElse(null);
                    if (bu == null && v != null) {
                        notes.add("Business Unit '" + v + "' is not supported");
                    }
                    e.setPrimaryBusinessUnit(bu);
                }
                case "Manager Email" -> {
                    String email = Emails.normalizeOrNull(v);
                    e.setManagerEmail(email);
                    Employee manager =
                            email == null ? null : identities.findUnique(email).orElse(null);
                    if (manager != null
                            && manager.getId() != null
                            && manager.getId().equals(e.getId())) {
                        manager = null;
                    }
                    if (email != null && manager == null) {
                        notes.add("manager " + email + " unresolved");
                    }
                    e.setManager(manager);
                }
                default -> {
                    // informational attributes such as the manager display name
                }
            }
        }
    }

    private Map<String, Object> snapshot(Employee e, Map<String, Object> keys) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String k : keys.keySet()) {
            Object v = switch (k) {
                case "Full Name" -> e.getFullName();
                case "Short Name" -> e.getShortName();
                case "Employee Type" ->
                    e.getEmployeeType() == null ? null : cap(e.getEmployeeType().name());
                case "Internal KLx" -> e.getInternalKlxCode();
                case "External KLx" -> e.getExternalKlxCode();
                case "Organization" -> e.getOrganization();
                case "Team" -> e.getTeamName();
                case "Email K Lx" -> e.getEmailKlx();
                case "Email" -> e.getEmail();
                case "Client Email" -> e.getClientEmail();
                case "Job Title" -> e.getJobTitle();
                case "Role" -> e.getHrRole();
                case "Entry Date" -> s(e.getEntryDate());
                case "Internalization Date" -> s(e.getInternalizationDate());
                case "Leave Date" -> s(e.getLeaveDate());
                case "Date Of Birth" -> s(e.getDateOfBirth());
                case "Is Active" -> e.isActive();
                case "Gender" ->
                    e.getGender() == null ? null : cap(e.getGender().name());
                case "Business Unit" ->
                    e.getPrimaryBusinessUnit() == null
                            ? null
                            : e.getPrimaryBusinessUnit().getCanonicalName();
                case "Manager Email" -> e.getManagerEmail();
                case "Manager" -> e.getManager() == null ? null : e.getManager().getFullName();
                default -> null;
            };
            out.put(k, v);
        }
        return out;
    }

    private MovementDto toDto(EmployeeMovement m, LocalDate ref) {
        Employee e = m.getEmployee();
        return new MovementDto(
                m.getId(),
                m.getMovementCode(),
                m.getScenario().name(),
                m.getEffectiveDate(),
                m.getProcessedAt() != null ? "APPLIED" : "PENDING",
                !m.getEffectiveDate().isAfter(ref),
                e == null ? null : e.getId(),
                e == null ? null : e.getFullName(),
                m.getEmployeeEmailBefore(),
                m.getEmployeeExternalIdBefore(),
                e == null ? null : e.getIfcamExternalId(),
                m.getBeforeState(),
                m.getAfterState(),
                m.getProcessedAt(),
                m.getProcessMessage(),
                m.getProvenance());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parse(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        return new LinkedHashMap<>(mapper.readValue(json, Map.class));
    }

    private static boolean looselyEqual(Object a, Object b) {
        String x = a == null ? null : String.valueOf(a).strip();
        String y = b == null ? null : String.valueOf(b).strip();
        if (x != null && y != null && x.length() >= 10 && y.length() >= 10 && x.matches("\\d{4}-\\d{2}-\\d{2}.*")) {
            return x.substring(0, 10).equals(y.substring(0, 10));
        }
        return Objects.equals(
                x == null ? null : x.toLowerCase(Locale.ROOT), y == null ? null : y.toLowerCase(Locale.ROOT));
    }

    private static String str(Object v) {
        if (v == null) {
            return null;
        }
        String s = String.valueOf(v).strip();
        return s.isEmpty() ? null : s;
    }

    private static LocalDate date(String v) {
        if (v == null) {
            return null;
        }
        return LocalDate.parse(v.length() > 10 ? v.substring(0, 10) : v);
    }

    private static String s(LocalDate d) {
        return d == null ? null : d.toString();
    }

    private static String cap(String v) {
        return v.charAt(0) + v.substring(1).toLowerCase(Locale.ROOT);
    }

    private static String trim(String v) {
        return v.length() > 2000 ? v.substring(0, 2000) : v;
    }

    private static String trim250(String v) {
        return v == null || v.length() <= 250 ? v : v.substring(0, 250);
    }
}
