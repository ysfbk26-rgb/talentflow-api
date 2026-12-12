package com.talentflow_api.config.service;

import com.talentflow_api.common.audit.AuditRecord;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.error.ResourceNotFoundException;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Persisted, editable business parameters (BR04 / section 3.4) and typed accessors for the engines. */
@Service
public class BusinessParameterService {

    public static final String REFERENCE_DATE = "reference.date";
    public static final String REPORTING_START = "reporting.interval.start";
    public static final String REPORTING_END = "reporting.interval.end";
    public static final String SHORT_MAX_HOURS = "course.short-max-hours";
    public static final String WARNING_SHORT = "warning.training.short-days";
    public static final String WARNING_LONG = "warning.training.long-days";
    public static final String WARNING_CERTIFICATION = "warning.certification.days";
    public static final String PIFOR_DEADLINE_DAYS = "pifor.initial-deadline-days";

    /** Keys whose change invalidates the persisted compliance results. */
    public static final Set<String> COMPLIANCE_KEYS = Set.of(
            REFERENCE_DATE, SHORT_MAX_HOURS, WARNING_SHORT, WARNING_LONG, WARNING_CERTIFICATION, PIFOR_DEADLINE_DAYS);

    public record ParameterDto(
            String key,
            String value,
            String defaultValue,
            String valueType,
            String description,
            String category,
            BigDecimal minValue,
            BigDecimal maxValue,
            boolean editable,
            boolean modified,
            Instant updatedAt,
            String updatedBy) {}

    /** Snapshot used by one compliance calculation. */
    public record ComplianceParameters(
            LocalDate referenceDate,
            BigDecimal shortMaxHours,
            int shortWindowDays,
            int longWindowDays,
            int certificationWindowDays,
            int piforInitialDeadlineDays) {}

    /** Published after a successful update or reset so derived results can be recalculated. */
    public record ParameterChangedEvent(String key) {}

    private static final String SELECT = """
            select param_key, param_value, default_value, value_type, description, category, min_value, max_value,
                   editable, updated_at, updated_by
            from business_parameters
            """;

    private final JdbcTemplate jdbc;
    private final AuditTrail auditTrail;
    private final ApplicationEventPublisher events;

    public BusinessParameterService(JdbcTemplate jdbc, AuditTrail auditTrail, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.auditTrail = auditTrail;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<ParameterDto> list() {
        return jdbc.query(SELECT + " order by category, param_key", (rs, i) -> map(rs));
    }

    @Transactional(readOnly = true)
    public ParameterDto get(String key) {
        List<ParameterDto> rows = jdbc.query(SELECT + " where param_key = ?", (rs, i) -> map(rs), key);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("Business parameter", key);
        }
        return rows.getFirst();
    }

    @Transactional
    public ParameterDto update(String key, String rawValue, String actorRole) {
        ParameterDto current = get(key);
        if (!current.editable()) {
            throw new DomainException(
                    "parameter-not-editable", HttpStatus.CONFLICT, key + " is fixed by the functional design");
        }
        String value = normalize(current, rawValue);
        validateCrossField(key, value);
        return write(current, value, actorRole, "BUSINESS_PARAMETER_UPDATED");
    }

    @Transactional
    public ParameterDto reset(String key, String actorRole) {
        ParameterDto current = get(key);
        return write(current, current.defaultValue(), actorRole, "BUSINESS_PARAMETER_RESET");
    }

    private ParameterDto write(ParameterDto current, String value, String actorRole, String eventType) {
        if (value.equals(current.value())) {
            return current;
        }
        jdbc.update(
                "update business_parameters set param_value = ?, updated_at = ?, updated_by = ? where param_key = ?",
                value,
                Timestamp.from(Instant.now()),
                actorRole == null ? "system" : actorRole,
                current.key());
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("value", current.value());
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("value", value);
        auditTrail.record(new AuditRecord(
                eventType,
                "BusinessParameter",
                current.key(),
                actorRole,
                before,
                after,
                null,
                null,
                current.key() + ": " + current.value() + " -> " + value));
        events.publishEvent(new ParameterChangedEvent(current.key()));
        return get(current.key());
    }

    static String normalize(ParameterDto p, String raw) {
        if (raw == null || raw.isBlank()) {
            throw invalid(p.key(), "a value is required");
        }
        String value = raw.strip();
        switch (p.valueType()) {
            case "DATE" -> {
                try {
                    value = LocalDate.parse(value).toString();
                } catch (DateTimeParseException e) {
                    throw invalid(p.key(), "expected an ISO date (yyyy-MM-dd)");
                }
            }
            case "INTEGER" -> {
                long parsed;
                try {
                    parsed = Long.parseLong(value);
                } catch (NumberFormatException e) {
                    throw invalid(p.key(), "expected a whole number");
                }
                checkRange(p, BigDecimal.valueOf(parsed));
                value = Long.toString(parsed);
            }
            case "DECIMAL" -> {
                BigDecimal parsed;
                try {
                    parsed = new BigDecimal(value);
                } catch (NumberFormatException e) {
                    throw invalid(p.key(), "expected a decimal number");
                }
                checkRange(p, parsed);
                value = parsed.stripTrailingZeros().toPlainString();
            }
            case "BOOLEAN" -> {
                String lower = value.toLowerCase(Locale.ROOT);
                if (!lower.equals("true") && !lower.equals("false")) {
                    throw invalid(p.key(), "expected true or false");
                }
                value = lower;
            }
            default -> {
                if (value.length() > 4000) {
                    throw invalid(p.key(), "at most 4000 characters");
                }
            }
        }
        return value;
    }

    private static void checkRange(ParameterDto p, BigDecimal value) {
        if (p.minValue() != null && value.compareTo(p.minValue()) < 0) {
            throw invalid(
                    p.key(),
                    "must be at least " + p.minValue().stripTrailingZeros().toPlainString());
        }
        if (p.maxValue() != null && value.compareTo(p.maxValue()) > 0) {
            throw invalid(
                    p.key(),
                    "must be at most " + p.maxValue().stripTrailingZeros().toPlainString());
        }
    }

    private void validateCrossField(String key, String value) {
        if (key.equals(REPORTING_START) && LocalDate.parse(value).isAfter(date(REPORTING_END))) {
            throw invalid(key, "the reporting interval start must not be after its end");
        }
        if (key.equals(REPORTING_END) && LocalDate.parse(value).isBefore(date(REPORTING_START))) {
            throw invalid(key, "the reporting interval end must not be before its start");
        }
    }

    private static DomainException invalid(String key, String reason) {
        return new DomainException(
                "invalid-parameter", HttpStatus.BAD_REQUEST, "Invalid value for " + key + ": " + reason);
    }

    private String raw(String key) {
        List<String> values =
                jdbc.queryForList("select param_value from business_parameters where param_key = ?", String.class, key);
        if (values.isEmpty()) {
            throw new IllegalStateException("Missing business parameter " + key);
        }
        return values.getFirst();
    }

    public LocalDate date(String key) {
        return LocalDate.parse(raw(key));
    }

    public int integer(String key) {
        return Integer.parseInt(raw(key));
    }

    public BigDecimal decimal(String key) {
        return new BigDecimal(raw(key));
    }

    public LocalDate referenceDate() {
        return date(REFERENCE_DATE);
    }

    public ComplianceParameters complianceParameters() {
        return new ComplianceParameters(
                referenceDate(),
                decimal(SHORT_MAX_HOURS),
                integer(WARNING_SHORT),
                integer(WARNING_LONG),
                integer(WARNING_CERTIFICATION),
                integer(PIFOR_DEADLINE_DAYS));
    }

    private static ParameterDto map(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp updated = rs.getTimestamp("updated_at");
        String value = rs.getString("param_value");
        String defaultValue = rs.getString("default_value");
        return new ParameterDto(
                rs.getString("param_key"),
                value,
                defaultValue,
                rs.getString("value_type"),
                rs.getString("description"),
                rs.getString("category"),
                rs.getBigDecimal("min_value"),
                rs.getBigDecimal("max_value"),
                rs.getBoolean("editable"),
                !value.equals(defaultValue),
                updated == null ? null : updated.toInstant(),
                rs.getString("updated_by"));
    }
}
