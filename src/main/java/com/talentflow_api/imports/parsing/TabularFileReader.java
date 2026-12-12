package com.talentflow_api.imports.parsing;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.commons.io.input.BOMInputStream;

/**
 * Reads CSV (UTF-8, optional BOM, comma or semicolon auto-detected) and XLSX (first sheet) files.
 * XLSX date cells become ISO-8601 local date-times, booleans become {@code true}/{@code false}.
 */
public final class TabularFileReader {

    private TabularFileReader() {}

    public static TabularData read(String fileName, byte[] content) {
        if (content == null || content.length == 0) {
            throw new ImportFormatException("The uploaded file is empty");
        }
        String lower = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".xlsx") || lower.endsWith(".xls")) {
            return readWorkbook(content);
        }
        if (lower.endsWith(".csv") || lower.endsWith(".txt")) {
            return readCsv(content);
        }
        throw new ImportFormatException("Unsupported file type; expected .csv or .xlsx: " + fileName);
    }

    static TabularData readCsv(byte[] content) {
        char delimiter = detectDelimiter(content);
        CSVFormat format = CSVFormat.DEFAULT
                .builder()
                .setDelimiter(delimiter)
                .setHeader()
                .setSkipHeaderRecord(true)
                .setAllowMissingColumnNames(true)
                .setIgnoreEmptyLines(true)
                .setTrim(false)
                .get();
        try (InputStream bom = BOMInputStream.builder()
                        .setInputStream(new ByteArrayInputStream(content))
                        .get();
                Reader reader = new InputStreamReader(bom, StandardCharsets.UTF_8);
                CSVParser parser = CSVParser.parse(reader, format)) {
            List<String> headers = parser.getHeaderNames().stream()
                    .map(String::strip)
                    .filter(header -> !header.isEmpty())
                    .toList();
            List<SourceRecord> records = new ArrayList<>();
            for (CSVRecord csvRecord : parser) {
                Map<String, String> values = new LinkedHashMap<>();
                for (String header : parser.getHeaderNames()) {
                    String key = header.strip();
                    if (!key.isEmpty() && csvRecord.isMapped(header) && csvRecord.isSet(header)) {
                        values.put(key, csvRecord.get(header));
                    }
                }
                // Physical line numbers would be misleading for quoted multi-line cells; record number + 1 is the
                // spreadsheet row the user sees (header = row 1).
                SourceRecord record = new SourceRecord((int) csvRecord.getRecordNumber() + 1, values);
                if (!record.isBlank()) {
                    records.add(record);
                }
            }
            return new TabularData(headers, records);
        } catch (IOException | IllegalArgumentException | IllegalStateException exception) {
            throw new ImportFormatException("The CSV file could not be read: " + exception.getMessage());
        }
    }

    static char detectDelimiter(byte[] content) {
        int end = 0;
        while (end < content.length && content[end] != '\n') {
            end++;
        }
        String firstLine = new String(content, 0, end, StandardCharsets.UTF_8);
        long semicolons = firstLine.chars().filter(c -> c == ';').count();
        long commas = firstLine.chars().filter(c -> c == ',').count();
        return semicolons > commas ? ';' : ',';
    }

    static TabularData readWorkbook(byte[] content) {
        try {
            return XlsxSheetReader.read(content);
        } catch (ImportFormatException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ImportFormatException("The workbook could not be read: " + exception.getMessage());
        }
    }
}
