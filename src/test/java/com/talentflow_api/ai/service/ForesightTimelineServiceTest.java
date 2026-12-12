package com.talentflow_api.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ForesightTimelineServiceTest {

    @Test
    void stillCompliantBeforeDeadline() {
        double[] obligation = {5, 0.8};
        assertThat(ForesightTimelineService.stillCompliant(obligation, 5, false))
                .isEqualTo(1.0);
        assertThat(ForesightTimelineService.stillCompliant(obligation, 3, true)).isEqualTo(1.0);
    }

    @Test
    void stillCompliantAfterDeadlineAppliesMissChance() {
        double[] obligation = {2, 0.5};
        assertThat(ForesightTimelineService.stillCompliant(obligation, 3, false))
                .isEqualTo(0.5);
        double nudged = ForesightTimelineService.stillCompliant(obligation, 3, true);
        assertThat(nudged).isEqualTo(1.0 - 0.5 * (1 - ForesightTimelineService.REMINDER_MISS_CUT));
    }

    @Test
    void stillCompliantZeroMissIsFullCompliance() {
        double[] obligation = {1, 0.0};
        assertThat(ForesightTimelineService.stillCompliant(obligation, 10, false))
                .isEqualTo(1.0);
    }
}
