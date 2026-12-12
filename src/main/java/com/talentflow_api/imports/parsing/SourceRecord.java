package com.talentflow_api.imports.parsing;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One data row addressed by its literal source header.
 *
 * @param rowNumber 1-based physical row number in the source file, header row included (first data row is 2)
 * @param values header to trimmed cell text; blank cells are absent
 */
public record SourceRecord(int rowNumber, Map<String, String> values) {

    public SourceRecord {
        values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    /** Trimmed value, or {@code null} when the cell is blank or the header is absent. */
    public String get(String header) {
        String value = values.get(header);
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public String require(String header) {
        String value = get(header);
        if (value == null) {
            throw new InvalidRowException("Missing required value for column '" + header + "'");
        }
        return value;
    }

    public boolean isBlank() {
        return values.values().stream().allMatch(value -> value == null || value.isBlank());
    }
}
