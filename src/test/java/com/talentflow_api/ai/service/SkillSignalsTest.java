package com.talentflow_api.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class SkillSignalsTest {

    @Test
    void learningLevelCapsAtOne() {
        SkillSignals.Learning learning = new SkillSignals.Learning();
        learning.points.put("code", SkillSignals.SOLID_HOURS);
        learning.points.put("cloud", SkillSignals.SOLID_HOURS * 2);

        assertThat(learning.level("code")).isEqualTo(1.0);
        assertThat(learning.level("cloud")).isEqualTo(1.0);
        assertThat(learning.level("missing")).isZero();
    }

    @Test
    void learningBreadthSumsCappedLevels() {
        SkillSignals.Learning learning = new SkillSignals.Learning();
        learning.points.put("code", SkillSignals.SOLID_HOURS);
        learning.points.put("cloud", SkillSignals.SOLID_HOURS / 2);

        assertThat(learning.breadth()).isEqualTo(1.5);
    }

    @Test
    void courseRecordHoldsTaxonomyFields() {
        UUID id = UUID.randomUUID();
        SkillSignals.Course course = new SkillSignals.Course(
                id,
                "LINKEDIN",
                "Introduction to Docker",
                "Tech",
                true,
                1.25,
                true,
                SkillTaxonomy.classify("Introduction to Docker", "LINKEDIN"));

        assertThat(course.skills()).contains("cloud");
        assertThat(course.hoursEstimated()).isTrue();
        assertThat(course.id()).isEqualTo(id);
    }
}
