package com.talentflow_api.ifcam.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class IfcamFormatTest {

    private static Map<String, String> previous(String ext, String pifor, String lang) {
        Map<String, String> raw = new LinkedHashMap<>();
        raw.put("ExternalID", ext);
        raw.put("Login", " a@example.invalid ");
        raw.put("Email", "a@example.invalid");
        raw.put("LastName", "Doe");
        raw.put("FirstName", "Ann");
        raw.put("Category", "KLx_Int");
        raw.put("JobStartedOn", "01/02/2021");
        raw.put("ManagerExternalId", "I1");
        raw.put("PasswordClear!", "secret");
        raw.put("Language!", lang);
        raw.put("OptionalField4#", pifor);
        raw.put("OptionalEnumField42", "");
        raw.put("", "");
        return raw;
    }

    @Test
    void hasTheExact28HeadersInOrder() {
        assertThat(IfcamFormat.HEADERS).hasSize(28);
        assertThat(IfcamFormat.HEADERS.getFirst()).isEqualTo("ExternalId");
        assertThat(IfcamFormat.HEADERS.get(10)).isEqualTo("JobStartedOn#");
        assertThat(IfcamFormat.HEADERS.get(25)).isEqualTo("OptionalEnumField4#");
        assertThat(IfcamFormat.HEADERS.getLast()).isEqualTo("ImportName");
    }

    @Test
    void normalizesPreviousDirectoryWithoutBusinessChanges() {
        Map<String, String> row = IfcamFormat.normalizePrevious(previous("I9", "GRB| GRA |GRB", "x"), "2");
        assertThat(row).hasSize(28);
        assertThat(row.get("ExternalId")).isEqualTo("I9");
        assertThat(row.get("Mail")).isEqualTo("a@example.invalid");
        assertThat(row.get("Login")).isEqualTo("a@example.invalid");
        assertThat(row.get("JobStartedOn#")).isEqualTo("01/02/2021");
        assertThat(row.get("ManagerExternalId#")).isEqualTo("I1");
        assertThat(row.get("PasswordClear!")).isEmpty();
        assertThat(row.get("Language!")).isEqualTo("2");
        assertThat(row.get("OptionalField4#")).isEqualTo("GRA|GRB");
        assertThat(row.get("OptionalEnumField4#")).isEmpty();
        assertThat(row.get("ImportName")).isEqualTo("Generic");
        Map<String, String> same = new LinkedHashMap<>(row);
        same.put("OptionalField4#", "GRB|GRA");
        assertThat(IfcamFormat.diff(List.of(row), List.of(same))).isEmpty();
    }

    @Test
    void diffEmitsAddedRemovedAndOneModifiedLinePerField() {
        Map<String, String> a = IfcamFormat.normalizePrevious(previous("I1", "GRA", "1"), "2");
        Map<String, String> b = IfcamFormat.normalizePrevious(previous("I2", "GRA", "1"), "2");
        Map<String, String> a2 = new LinkedHashMap<>(a);
        a2.put("Code", "K1");
        a2.put("Category", "KLx_Ext");
        Map<String, String> n = IfcamFormat.emptyRow();
        n.put("ExternalId", "NEW-K9");
        List<IfcamFormat.Change> changes = IfcamFormat.diff(List.of(a, b), List.of(a2, n));
        assertThat(changes)
                .extracting(IfcamFormat.Change::action)
                .containsExactly("MODIFIED", "MODIFIED", "ADDED", "REMOVED");
        assertThat(changes.get(0).field()).isEqualTo("Category");
        assertThat(changes.get(0).before()).isEqualTo("KLx_Int");
        assertThat(changes.get(0).after()).isEqualTo("KLx_Ext");
        assertThat(changes.get(2).field()).isEqualTo("*");
        assertThat(changes.get(2).after()).startsWith("{\"ExternalId\": \"NEW-K9\"");
        assertThat(changes.get(2).before()).isNull();
        assertThat(changes.get(3).before()).contains("\"ExternalId\": \"I2\"");
    }

    @Test
    void csvEncodingsUseBomDelimitersAndCrlf() {
        Map<String, String> row = IfcamFormat.emptyRow();
        row.put("ExternalId", "I1");
        row.put("PositionTitle", "Lead; \"Ops\"");
        String dir = new String(IfcamFormat.directoryCsv(List.of(row)), StandardCharsets.UTF_8);
        assertThat(dir).startsWith("\uFEFFExternalId;Login;LastName");
        assertThat(dir).contains("\"Lead; \"\"Ops\"\"\"");
        assertThat(dir.split("\r\n")).hasSize(2);
        assertThat(dir.split("\r\n")[0].split(";", -1)).hasSize(28);
        String report = new String(
                IfcamFormat.changeReportCsv(List.of(new IfcamFormat.Change("I1", "MODIFIED", "Code", "a,b", "c", 0))),
                StandardCharsets.UTF_8);
        assertThat(report).isEqualTo("\uFEFFExternalId,Action,Field,Before,After\r\nI1,Modified,Code,\"a,b\",c\r\n");
    }
}
