package com.talentflow_api.compliance.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentflow_api.compliance.domain.ComplianceStatus;
import com.talentflow_api.compliance.domain.EmployeeComplianceState;
import com.talentflow_api.compliance.domain.TrainingStatus;
import com.talentflow_api.compliance.service.ComplianceRules.Evidence;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class ComplianceRulesTest {

    private static final LocalDate REF = LocalDate.of(2026, 12, 10);

    @Test
    void completionOverridesOverdue() {
        assertThat(ComplianceRules.deadlineCompliance(true, REF.minusDays(30), 15, REF))
                .isEqualTo(ComplianceStatus.COMPLIANT);
        assertThat(ComplianceRules.trainingStatus(true, REF.minusDays(30), null, REF))
                .isEqualTo(TrainingStatus.COMPLETED);
    }

    @Test
    void dueTodayIsAtRiskAndTomorrowNonCompliant() {
        assertThat(ComplianceRules.deadlineCompliance(false, REF, 15, REF)).isEqualTo(ComplianceStatus.AT_RISK);
        assertThat(ComplianceRules.trainingStatus(false, REF, null, REF)).isEqualTo(TrainingStatus.NOT_STARTED);
        assertThat(ComplianceRules.deadlineCompliance(false, REF, 15, REF.plusDays(1)))
                .isEqualTo(ComplianceStatus.NON_COMPLIANT);
        assertThat(ComplianceRules.trainingStatus(false, REF, null, REF.plusDays(1)))
                .isEqualTo(TrainingStatus.NOT_COMPLETED);
    }

    @Test
    void warningWindowIsInclusive() {
        assertThat(ComplianceRules.deadlineCompliance(false, REF.plusDays(15), 15, REF))
                .isEqualTo(ComplianceStatus.AT_RISK);
        assertThat(ComplianceRules.deadlineCompliance(false, REF.plusDays(16), 15, REF))
                .isEqualTo(ComplianceStatus.COMPLIANT);
    }

    @Test
    void twentyHourBoundaryUsesShortWindowAndMissingDurationIsShort() {
        BigDecimal max = BigDecimal.valueOf(20);
        assertThat(ComplianceRules.trainingWindow(BigDecimal.valueOf(20), max, 15, 30))
                .isEqualTo(15);
        assertThat(ComplianceRules.trainingWindow(new BigDecimal("20.5"), max, 15, 30))
                .isEqualTo(30);
        assertThat(ComplianceRules.trainingWindow(null, max, 15, 30)).isEqualTo(15);
    }

    @Test
    void inProgressNeedsPositiveProgress() {
        assertThat(ComplianceRules.trainingStatus(false, REF.plusDays(5), BigDecimal.TEN, REF))
                .isEqualTo(TrainingStatus.IN_PROGRESS);
        assertThat(ComplianceRules.trainingStatus(false, REF.plusDays(5), BigDecimal.ZERO, REF))
                .isEqualTo(TrainingStatus.NOT_STARTED);
    }

    @Test
    void evidenceAfterReferenceDateIsIgnored() {
        var summary = ComplianceRules.summarize(
                List.of(new Evidence(true, REF.plusDays(1), REF.plusDays(1), BigDecimal.valueOf(100))), REF);
        assertThat(summary.completed()).isFalse();
        var earlier = ComplianceRules.summarize(
                List.of(
                        new Evidence(true, REF.minusDays(3), REF.minusDays(3), null),
                        new Evidence(true, REF.minusDays(9), REF.minusDays(9), null)),
                REF);
        assertThat(earlier.completed()).isTrue();
        assertThat(earlier.completionDate()).isEqualTo(REF.minusDays(9));
    }

    @Test
    void employeeRollUpPrecedence() {
        assertThat(ComplianceRules.rollUp(false, List.of(ComplianceStatus.NON_COMPLIANT)))
                .isEqualTo(EmployeeComplianceState.NON_COMPLIANT);
        assertThat(ComplianceRules.rollUp(false, List.of(ComplianceStatus.AT_RISK)))
                .isEqualTo(EmployeeComplianceState.UNRESOLVED);
        assertThat(ComplianceRules.rollUp(true, List.of(ComplianceStatus.COMPLIANT, ComplianceStatus.AT_RISK)))
                .isEqualTo(EmployeeComplianceState.AT_RISK);
        assertThat(ComplianceRules.rollUp(true, List.of(ComplianceStatus.COMPLIANT)))
                .isEqualTo(EmployeeComplianceState.COMPLIANT);
        assertThat(ComplianceRules.rollUp(true, List.of())).isEqualTo(EmployeeComplianceState.NOT_APPLICABLE);
    }

    @Test
    void activeOnReferenceDate() {
        assertThat(ComplianceRules.activeOn(true, REF, null, REF)).isTrue();
        assertThat(ComplianceRules.activeOn(true, REF.plusDays(1), null, REF)).isFalse();
        assertThat(ComplianceRules.activeOn(true, null, REF, REF)).isFalse();
        assertThat(ComplianceRules.activeOn(false, null, null, REF)).isFalse();
    }

    @Test
    void zeroDenominatorIsNotApplicable() {
        assertThat(ComplianceRules.rate(0, 0)).isNull();
        assertThat(ComplianceRules.rate(1, 3).doubleValue())
                .isCloseTo(33.3333333333, org.assertj.core.data.Offset.offset(1e-9));
    }
}
