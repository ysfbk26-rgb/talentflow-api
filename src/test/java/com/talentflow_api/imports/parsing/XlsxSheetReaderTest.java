package com.talentflow_api.imports.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class XlsxSheetReaderTest {

    @Test
    void readsFirstSheetWithTypedCells() throws Exception {
        byte[] workbook;
        try (XSSFWorkbook wb = new XSSFWorkbook();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Data");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("Name");
            header.createCell(1).setCellValue("Active");
            Row row = sheet.createRow(1);
            row.createCell(0).setCellValue("Sam");
            row.createCell(1).setCellValue(false);
            wb.write(out);
            workbook = out.toByteArray();
        }

        TabularData data = XlsxSheetReader.read(workbook);

        assertThat(data.headers()).containsExactly("Name", "Active");
        assertThat(data.records()).hasSize(1);
        assertThat(data.records().getFirst().get("Name")).isEqualTo("Sam");
        assertThat(data.records().getFirst().get("Active")).isEqualTo("false");
    }

    @Test
    void readsDateStyledNumericCells() throws Exception {
        byte[] workbook;
        try (XSSFWorkbook wb = new XSSFWorkbook();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Data");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("When");
            Row row = sheet.createRow(1);
            CellStyle dateStyle = wb.createCellStyle();
            dateStyle.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("yyyy-mm-dd"));
            row.createCell(0).setCellValue(LocalDateTime.of(2024, 1, 15, 9, 30));
            row.getCell(0).setCellStyle(dateStyle);
            wb.write(out);
            workbook = out.toByteArray();
        }

        TabularData data = XlsxSheetReader.read(workbook);

        assertThat(data.records().getFirst().get("When")).isEqualTo("2024-01-15T09:30:00");
    }

    @Test
    void rejectsWorkbookWithoutHeaders() {
        byte[] empty;
        try (XSSFWorkbook wb = new XSSFWorkbook();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            wb.createSheet("Only");
            wb.write(out);
            empty = out.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        assertThatThrownBy(() -> XlsxSheetReader.read(empty))
                .isInstanceOf(ImportFormatException.class)
                .hasMessageContaining("no header row");
    }
}
