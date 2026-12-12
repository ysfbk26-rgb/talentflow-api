package com.talentflow_api.ifcam.service;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Pure IFCAM directory contract (FD section 3.5 / 3.10): the 28 canonical headers, previous-directory
 * normalization, field-level diff and the two CSV encodings. No Spring or database dependency.
 */
public final class IfcamFormat {

    public static final List<String> HEADERS = List.of(
            "ExternalId",
            "Login",
            "LastName",
            "FirstName",
            "Mail",
            "Import_DomainExternalId",
            "Structures.Structure.ExternalId",
            "Import_CodeProfils",
            "Prefix",
            "PositionTitle",
            "JobStartedOn#",
            "Category",
            "ManagerExternalId#",
            "Code",
            "PasswordClear!",
            "Gender",
            "BornOn",
            "DomainStartedOn#",
            "StartedOn#",
            "FinishedOn#",
            "Language!",
            "OptionalField1",
            "OptionalField2",
            "OptionalField3",
            "OptionalField4#",
            "OptionalEnumField4#",
            "OptionalField5",
            "ImportName");

    public static final Set<String> DATE_FIELDS =
            Set.of("JobStartedOn#", "BornOn", "DomainStartedOn#", "StartedOn#", "FinishedOn#");

    public static final Map<String, String> PREVIOUS_RENAMES = Map.of(
            "ExternalID", "ExternalId",
            "Email", "Mail",
            "JobStartedOn", "JobStartedOn#",
            "ManagerExternalId", "ManagerExternalId#",
            "DomainStartedOn", "DomainStartedOn#",
            "StartedOn", "StartedOn#",
            "FinishedOn", "FinishedOn#",
            "OptionalEnumField42", "OptionalEnumField4#");

    public static final String IMPORT_NAME = "Generic";
    public static final String PIFOR_FIELD = "OptionalField4#";
    public static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public record Change(String externalId, String action, String field, String before, String after, int sortOrder) {}

    private IfcamFormat() {}

    public static String clean(String value) {
        return value == null ? "" : value.strip();
    }

    public static String normalizePifor(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return Arrays.stream(value.split("\\|"))
                .map(String::strip)
                .filter(s -> !s.isEmpty())
                .distinct()
                .sorted()
                .collect(Collectors.joining("|"));
    }

    public static String normalizeLanguage(String value, String defaultLanguage) {
        String v = clean(value);
        return "1".equals(v) || "2".equals(v) ? v : defaultLanguage;
    }

    public static String formatDate(LocalDate date) {
        return date == null ? "" : DATE.format(date);
    }

    public static LocalDate parseDate(String value) {
        String v = clean(value);
        if (v.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(v, DATE);
        } catch (DateTimeParseException e) {
            try {
                return LocalDate.parse(v.length() >= 10 ? v.substring(0, 10) : v);
            } catch (DateTimeParseException ignored) {
                return null;
            }
        }
    }

    /** First token = FirstName, remaining tokens = LastName. */
    public static String[] splitName(String fullName) {
        String v = clean(fullName).replaceAll("\\s+", " ");
        int space = v.indexOf(' ');
        return space < 0 ? new String[] {v, ""} : new String[] {v.substring(0, space), v.substring(space + 1)};
    }

    /** Empty canonical row with the documented defaults. */
    public static Map<String, String> emptyRow() {
        Map<String, String> row = new LinkedHashMap<>();
        HEADERS.forEach(h -> row.put(h, ""));
        row.put("ImportName", IMPORT_NAME);
        return row;
    }

    /**
     * Normalizes a previous-directory row into the 28-column schema: header renames only, trimmed values, blank
     * PasswordClear! and OptionalField5, ImportName Generic, blank/invalid language to the default and sorted PIFOR
     * tokens. These operations alone never produce Modified events.
     */
    public static Map<String, String> normalizePrevious(Map<String, String> raw, String defaultLanguage) {
        Map<String, String> row = emptyRow();
        for (Map.Entry<String, String> e : raw.entrySet()) {
            if (e.getKey() == null) {
                continue;
            }
            String header =
                    PREVIOUS_RENAMES.getOrDefault(e.getKey().strip(), e.getKey().strip());
            if (row.containsKey(header)) {
                row.put(header, clean(e.getValue()));
            }
        }
        row.put("PasswordClear!", "");
        row.put("OptionalField5", "");
        row.put("ImportName", IMPORT_NAME);
        row.put("Language!", normalizeLanguage(row.get("Language!"), defaultLanguage));
        row.put(PIFOR_FIELD, normalizePifor(row.get(PIFOR_FIELD)));
        for (String d : DATE_FIELDS) {
            LocalDate parsed = parseDate(row.get(d));
            row.put(d, parsed == null ? row.get(d) : formatDate(parsed));
        }
        return row;
    }

    /** Field-level comparison by ExternalId: Added/Removed carry the full JSON row, Modified one line per field. */
    public static List<Change> diff(List<Map<String, String>> baseline, List<Map<String, String>> output) {
        Map<String, Map<String, String>> before = new LinkedHashMap<>();
        baseline.forEach(r -> before.putIfAbsent(r.get("ExternalId"), r));
        Set<String> seen = new java.util.HashSet<>();
        List<Change> changes = new ArrayList<>();
        int order = 0;
        for (Map<String, String> row : output) {
            String id = row.get("ExternalId");
            seen.add(id);
            Map<String, String> old = before.get(id);
            if (old == null) {
                changes.add(new Change(id, "ADDED", "*", null, toJson(row), order++));
                continue;
            }
            for (String h : HEADERS) {
                if (h.equals("ExternalId")) {
                    continue;
                }
                String a = comparable(h, old.get(h));
                String b = comparable(h, row.get(h));
                if (!a.equals(b)) {
                    changes.add(new Change(id, "MODIFIED", h, clean(old.get(h)), clean(row.get(h)), order++));
                }
            }
        }
        for (Map.Entry<String, Map<String, String>> e : before.entrySet()) {
            if (!seen.contains(e.getKey())) {
                changes.add(new Change(e.getKey(), "REMOVED", "*", toJson(e.getValue()), null, order++));
            }
        }
        return changes;
    }

    static String comparable(String header, String value) {
        return PIFOR_FIELD.equals(header) ? normalizePifor(value) : clean(value);
    }

    public static String toJson(Map<String, String> row) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (String h : HEADERS) {
            if (!first) {
                sb.append(", ");
            }
            first = false;
            sb.append('"')
                    .append(escapeJson(h))
                    .append("\": \"")
                    .append(escapeJson(clean(row.get(h))))
                    .append('"');
        }
        return sb.append('}').toString();
    }

    private static String escapeJson(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }

    /** UTF-8 BOM, semicolon delimiter, standard double-quote escaping, CRLF, the 28 literal headers. */
    public static byte[] directoryCsv(List<Map<String, String>> rows) {
        StringBuilder sb = new StringBuilder();
        appendLine(sb, HEADERS, ';');
        for (Map<String, String> row : rows) {
            appendLine(sb, HEADERS.stream().map(h -> clean(row.get(h))).toList(), ';');
        }
        return withBom(sb);
    }

    /** ExternalId, Action, Field, Before, After with UTF-8 BOM, comma delimiter, standard quoting and CRLF. */
    public static byte[] changeReportCsv(List<Change> changes) {
        StringBuilder sb = new StringBuilder();
        appendLine(sb, List.of("ExternalId", "Action", "Field", "Before", "After"), ',');
        for (Change c : changes) {
            appendLine(
                    sb,
                    List.of(
                            c.externalId(),
                            actionLabel(c.action()),
                            c.field(),
                            c.before() == null ? "" : c.before(),
                            c.after() == null ? "" : c.after()),
                    ',');
        }
        return withBom(sb);
    }

    public static String actionLabel(String action) {
        return switch (action) {
            case "ADDED" -> "Added";
            case "REMOVED" -> "Removed";
            default -> "Modified";
        };
    }

    static String quote(String value, char delimiter) {
        String v = value == null ? "" : value;
        boolean needs =
                v.indexOf(delimiter) >= 0 || v.indexOf('"') >= 0 || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0;
        return needs ? '"' + v.replace("\"", "\"\"") + '"' : v;
    }

    private static void appendLine(StringBuilder sb, List<String> values, char delimiter) {
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                sb.append(delimiter);
            }
            sb.append(quote(values.get(i), delimiter));
        }
        sb.append("\r\n");
    }

    private static byte[] withBom(StringBuilder sb) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
        out.writeBytes(sb.toString().getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }
}
