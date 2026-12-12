package com.talentflow_api.imports.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.talentflow_api.imports.service.ImportDiagnosticCode;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CellValuesTest {

    private static SourceRecord row(String column, String value) {
        return new SourceRecord(2, Map.of(column, value));
    }

    @Test
    void parsesSourceDateFormats() {
        assertThat(CellValues.date(row("d", "20/05/2025"), "d")).hasToString("2025-05-20");
        assertThat(CellValues.date(row("d", "2019-12-03 00:00:00"), "d")).hasToString("2019-12-03");
        assertThat(CellValues.date(row("d", "2026-11-20"), "d")).hasToString("2026-11-20");
        assertThatThrownBy(() -> CellValues.date(row("d", "not a date"), "d")).isInstanceOf(InvalidRowException.class);
    }

    @Test
    void parsesLinkedInPacificTimestamps() {
        Instant instant = CellValues.linkedInInstant(row("t", "10/23/26, 8:18 AM"), "t");
        assertThat(instant).isEqualTo(Instant.parse("2026-10-23T15:18:00Z"));
    }

    @Test
    void convertsDurationsAndMinutesToHours() {
        assertThat(CellValues.durationAsHours(row("h", "01:04:47"), "h")).isEqualByComparingTo("1.0797");
        assertThat(CellValues.minutesAsHours(row("m", "64"), "m")).isEqualByComparingTo("1.0667");
    }

    @Test
    void percentRejectsOutOfRangeWithDiagnosticCode() {
        assertThat(CellValues.percent(row("p", "100%"), "p")).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThatThrownBy(() -> CellValues.percent(row("p", "150%"), "p"))
                .isInstanceOf(InvalidRowException.class)
                .extracting(e -> ((InvalidRowException) e).getCode())
                .isEqualTo(ImportDiagnosticCode.OUT_OF_RANGE);
    }
}
