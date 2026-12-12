package com.talentflow_api.imports.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class TabularFileReaderTest {

    private static final String BOM = "\uFEFF";

    @Test
    void readsSemicolonCsvWithBomAndAccentedHeaders() {
        String csv = BOM + "ExternalId;Email address;Code;Date de la première complétude;Temps passé (min)\r\n"
                + "H8001156;Martim.Teixeira.01032@example.invalid ;FOR-3194-ML;15/12/2023 15:29;64\r\n"
                + ";;;;\r\n";

        TabularData data =
                TabularFileReader.read("20261118_Extract_IFCAM - Copia.csv", csv.getBytes(StandardCharsets.UTF_8));

        assertThat(data.headers()).first().isEqualTo("ExternalId");
        assertThat(data.headers()).contains("Date de la première complétude", "Temps passé (min)");
        assertThat(data.records()).hasSize(1);
        SourceRecord record = data.records().getFirst();
        assertThat(record.rowNumber()).isEqualTo(2);
        assertThat(record.get("Email address")).isEqualTo("Martim.Teixeira.01032@example.invalid");
        assertThat(record.get("Temps passé (min)")).isEqualTo("64");
    }

    @Test
    void readsCommaCsvWithQuotedValues() {
        String csv = BOM + "Name,Email,Started (PST/PDT),Skills\n"
                + "Bruno Neves,bruno.neves.00736@example.invalid,\"10/23/26, 8:18 AM\",\"Project Management, Scheduling\"\n";

        TabularData data = TabularFileReader.read("LinkedIn.csv", csv.getBytes(StandardCharsets.UTF_8));

        assertThat(data.records().getFirst().get("Started (PST/PDT)")).isEqualTo("10/23/26, 8:18 AM");
        assertThat(data.records().getFirst().get("Skills")).isEqualTo("Project Management, Scheduling");
    }

    @Test
    void readsFirstWorkbookSheetWithNativeTypes() throws Exception {
        byte[] workbook;
        try (XSSFWorkbook wb = new XSSFWorkbook();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Sheet1");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("Full Name");
            header.createCell(1).setCellValue("Entry Date");
            header.createCell(2).setCellValue("Is Active");
            header.createCell(3).setCellValue("Internal KLx");
            Row row = sheet.createRow(1);
            row.createCell(0).setCellValue("Tiago Almeida");
            CellStyle dateStyle = wb.createCellStyle();
            dateStyle.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("yyyy-mm-dd"));
            row.createCell(1).setCellValue(LocalDateTime.of(2022, 11, 13, 12, 0));
            row.getCell(1).setCellStyle(dateStyle);
            row.createCell(2).setCellValue(true);
            row.createCell(3).setCellValue(42);
            wb.write(out);
            workbook = out.toByteArray();
        }

        TabularData data = TabularFileReader.read("KLx360_Employee_ 18 Nov 2026 15_15.xlsx", workbook);

        assertThat(data.headers()).containsExactly("Full Name", "Entry Date", "Is Active", "Internal KLx");
        SourceRecord record = data.records().getFirst();
        assertThat(record.get("Entry Date")).isEqualTo("2022-11-13T12:00:00");
        assertThat(record.get("Is Active")).isEqualTo("true");
        assertThat(record.get("Internal KLx")).isEqualTo("42");
        assertThat(CellValues.date(record, "Entry Date")).hasToString("2022-11-13");
    }

    @Test
    void rejectsUnsupportedOrEmptyFiles() {
        assertThatThrownBy(() -> TabularFileReader.read("x.pdf", new byte[] {1}))
                .isInstanceOf(ImportFormatException.class);
        assertThatThrownBy(() -> TabularFileReader.read("x.csv", new byte[0]))
                .isInstanceOf(ImportFormatException.class);
    }
}
