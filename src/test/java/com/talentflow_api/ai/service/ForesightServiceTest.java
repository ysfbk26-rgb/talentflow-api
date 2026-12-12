package com.talentflow_api.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentflow_api.ai.service.ForesightService.OpenObligation;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ForesightServiceTest {

    private static final LocalDate REF = LocalDate.of(2026, 6, 15);

    @Test
    void scoreMarksOverdueAndNonCompliantAsCertain() {
        OpenObligation overdue = obligation(REF.minusDays(2), "AT_RISK", BigDecimal.ZERO);
        assertThat(ForesightService.score(overdue, 10, REF)).isEqualTo(100);

        OpenObligation nonCompliant = obligation(REF.plusDays(5), "NON_COMPLIANT", BigDecimal.TEN);
        assertThat(ForesightService.score(nonCompliant, null, REF)).isEqualTo(100);
    }

    @Test
    void scoreIgnoresFarDeadlinesAndMissingDates() {
        OpenObligation far = obligation(REF.plusDays(ForesightService.HORIZON_DAYS + 1), "AT_RISK", null);
        assertThat(ForesightService.score(far, 0, REF)).isEqualTo(-1);
        OpenObligation noDate = obligation(null, "AT_RISK", null);
        assertThat(ForesightService.score(noDate, 0, REF)).isEqualTo(-1);
    }

    @Test
    void scoreWeightsPressureGapAndIdle() {
        OpenObligation dueSoon = obligation(REF.plusDays(5), "AT_RISK", BigDecimal.ZERO);
        int lowIdle = ForesightService.score(dueSoon, 0, REF);
        int highIdle = ForesightService.score(dueSoon, 60, REF);
        assertThat(highIdle).isGreaterThan(lowIdle);
        assertThat(ForesightService.shortTitle("Formation obligatoire / Mandatory safety"))
                .isEqualTo("Mandatory safety");
    }

    private static OpenObligation obligation(LocalDate target, String status, BigDecimal progress) {
        return new OpenObligation(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Alex",
                "BU",
                "Mandatory safety",
                "IFCAM",
                target,
                progress,
                status);
    }
}
