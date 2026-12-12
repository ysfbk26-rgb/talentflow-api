package com.talentflow_api.imports.parsing;

import java.util.List;

/** Parsed file content: literal headers in source order and the non-blank data rows. */
public record TabularData(List<String> headers, List<SourceRecord> records) {

    public TabularData {
        headers = List.copyOf(headers);
        records = List.copyOf(records);
    }
}
