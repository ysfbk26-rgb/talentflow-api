package com.talentflow_api.imports.parsing;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamReader;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.model.SharedStrings;
import org.apache.poi.xssf.model.StylesTable;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;

/**
 * Streaming reader for the first worksheet of an XLSX file. Supports every SpreadsheetML cell type, including the
 * ISO-8601 {@code t="d"} date cells written by some generators (the KLx360 export) that POI's DOM model rejects.
 * Dates become ISO local date-times, booleans {@code true}/{@code false}.
 */
final class XlsxSheetReader {

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private XlsxSheetReader() {}

    static TabularData read(byte[] content) throws Exception {
        try (OPCPackage pkg = OPCPackage.open(new ByteArrayInputStream(content))) {
            XSSFReader reader = new XSSFReader(pkg);
            SharedStrings sharedStrings = reader.getSharedStringsTable();
            StylesTable styles = reader.getStylesTable();
            Iterator<InputStream> sheets = reader.getSheetsData();
            if (!sheets.hasNext()) {
                throw new ImportFormatException("The workbook has no sheet");
            }
            try (InputStream sheet = sheets.next()) {
                return parse(sheet, sharedStrings, styles);
            }
        }
    }

    private static TabularData parse(InputStream sheet, SharedStrings sharedStrings, StylesTable styles)
            throws Exception {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        XMLStreamReader xml = factory.createXMLStreamReader(sheet);

        List<String> headers = null;
        Map<Integer, String> headerByColumn = new LinkedHashMap<>();
        List<SourceRecord> records = new ArrayList<>();
        TreeMap<Integer, String> rowValues = null;
        int rowNumber = 0;
        int nextColumn = 0;
        String cellType = null;
        String cellStyle = null;
        int cellColumn = 0;
        StringBuilder text = new StringBuilder();
        boolean capture = false;

        while (xml.hasNext()) {
            int event = xml.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                switch (xml.getLocalName()) {
                    case "row" -> {
                        rowValues = new TreeMap<>();
                        String r = xml.getAttributeValue(null, "r");
                        rowNumber = r == null ? rowNumber + 1 : Integer.parseInt(r);
                        nextColumn = 0;
                    }
                    case "c" -> {
                        String ref = xml.getAttributeValue(null, "r");
                        cellColumn = ref == null ? nextColumn : new CellReference(ref).getCol();
                        nextColumn = cellColumn + 1;
                        cellType = xml.getAttributeValue(null, "t");
                        cellStyle = xml.getAttributeValue(null, "s");
                        text.setLength(0);
                    }
                    case "v", "t" -> capture = true;
                    default -> {}
                }
            } else if (event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA) {
                if (capture) {
                    text.append(xml.getText());
                }
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                switch (xml.getLocalName()) {
                    case "v", "t" -> capture = false;
                    case "c" -> {
                        String value = convert(cellType, cellStyle, text.toString(), sharedStrings, styles);
                        if (value != null && rowValues != null) {
                            rowValues.put(cellColumn, value);
                        }
                    }
                    case "row" -> {
                        if (headers == null) {
                            rowValues.forEach((column, header) -> {
                                if (!header.isBlank()) {
                                    headerByColumn.put(column, header.strip());
                                }
                            });
                            headers = List.copyOf(headerByColumn.values());
                        } else {
                            Map<String, String> values = new LinkedHashMap<>();
                            TreeMap<Integer, String> current = rowValues;
                            headerByColumn.forEach((column, header) -> {
                                String value = current.get(column);
                                if (value != null) {
                                    values.put(header, value);
                                }
                            });
                            SourceRecord record = new SourceRecord(rowNumber, values);
                            if (!record.isBlank()) {
                                records.add(record);
                            }
                        }
                        rowValues = null;
                    }
                    default -> {}
                }
            }
        }
        if (headers == null) {
            throw new ImportFormatException("The first sheet has no header row");
        }
        return new TabularData(headers, records);
    }

    private static String convert(
            String type, String style, String raw, SharedStrings sharedStrings, StylesTable styles) {
        if (type == null || type.equals("n")) {
            if (raw.isEmpty()) {
                return null;
            }
            if (style != null && isDateStyle(styles, Integer.parseInt(style))) {
                LocalDateTime dateTime = DateUtil.getLocalDateTime(Double.parseDouble(raw));
                return ISO.format(dateTime);
            }
            return new BigDecimal(raw).stripTrailingZeros().toPlainString();
        }
        return switch (type) {
            case "s" -> sharedStrings.getItemAt(Integer.parseInt(raw.strip())).getString();
            case "b" -> "1".equals(raw.strip()) || "true".equalsIgnoreCase(raw.strip()) ? "true" : "false";
            case "d" -> raw.isEmpty() ? null : normalizeIsoDate(raw.strip());
            case "e" -> null;
            default -> raw; // inlineStr, str
        };
    }

    private static String normalizeIsoDate(String raw) {
        if (raw.length() == 10) {
            return raw + "T00:00:00";
        }
        String withoutZone = raw.endsWith("Z") ? raw.substring(0, raw.length() - 1) : raw;
        return ISO.format(LocalDateTime.parse(withoutZone));
    }

    private static boolean isDateStyle(StylesTable styles, int index) {
        if (styles == null || index >= styles.getNumCellStyles()) {
            return false;
        }
        XSSFCellStyle cellStyle = styles.getStyleAt(index);
        return DateUtil.isADateFormat(cellStyle.getDataFormat(), cellStyle.getDataFormatString());
    }
}
