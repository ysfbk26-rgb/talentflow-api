package com.talentflow_api.compliance.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentflow_api.compliance.service.LearningPathCalculator.ModuleState;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class LearningPathCalculatorTest {

    @Test
    void optionalModulesNeverChangeTheDenominator() {
        var p = LearningPathCalculator.compute(List.of(
                new ModuleState(true, true, null),
                new ModuleState(true, false, null),
                new ModuleState(false, true, null),
                new ModuleState(false, false, null)));
        assertThat(p.mandatoryTotal()).isEqualTo(2);
        assertThat(p.mandatoryCompleted()).isEqualTo(1);
        assertThat(p.progressPercent()).isEqualByComparingTo("50");
        assertThat(p.status()).isEqualTo("IN_PROGRESS");
    }

    @Test
    void completeOnlyWhenAllMandatoryModulesComplete() {
        var p = LearningPathCalculator.compute(List.of(
                new ModuleState(true, true, null),
                new ModuleState(true, true, null),
                new ModuleState(false, false, null)));
        assertThat(p.status()).isEqualTo("COMPLETED");
        assertThat(p.progressPercent()).isEqualByComparingTo("100");
    }

    @Test
    void notStartedWithoutAnyEvidence() {
        var p = LearningPathCalculator.compute(List.of(new ModuleState(true, false, BigDecimal.ZERO)));
        assertThat(p.status()).isEqualTo("NOT_STARTED");
        assertThat(p.progressPercent()).isEqualByComparingTo("0");
    }

    @Test
    void zeroMandatoryModulesIsNotApplicableWithDiagnostic() {
        var p = LearningPathCalculator.compute(List.of(new ModuleState(false, true, null)));
        assertThat(p.progressPercent()).isNull();
        assertThat(p.status()).isEqualTo("NOT_APPLICABLE");
        assertThat(p.diagnostic()).isEqualTo("ZERO_MANDATORY_MODULES");
    }
}
