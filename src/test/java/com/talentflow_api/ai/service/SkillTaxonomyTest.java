package com.talentflow_api.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SkillTaxonomyTest {

    @Test
    void skillLabelPhraseAndFamily() {
        assertThat(SkillTaxonomy.skill("ai")).map(SkillTaxonomy.Skill::label).contains("AI and GenAI");
        assertThat(SkillTaxonomy.skill("missing")).isEmpty();
        assertThat(SkillTaxonomy.label("cloud")).isEqualTo("Cloud and DevOps");
        assertThat(SkillTaxonomy.label("nope")).isEqualTo("nope");
        assertThat(SkillTaxonomy.phrase("cloud")).isEqualTo("cloud and DevOps");
        assertThat(SkillTaxonomy.phrase("ai")).isEqualTo("AI and GenAI");
        assertThat(SkillTaxonomy.family("engineering").id()).isEqualTo("engineering");
        assertThat(SkillTaxonomy.family("unknown").id()).isEqualTo("other");
    }

    @Test
    void normPadsAndStripsAccents() {
        assertThat(SkillTaxonomy.norm(null)).isEqualTo(" ");
        assertThat(SkillTaxonomy.norm("  Café: AI  ")).isEqualTo(" cafe ai ");
        assertThat(SkillTaxonomy.norm("Team Lead")).contains("team lead");
    }

    @Test
    void isNoiseFlagsCatalogueChaff() {
        assertThat(SkillTaxonomy.isNoise(null)).isTrue();
        assertThat(SkillTaxonomy.isNoise("   ")).isTrue();
        assertThat(SkillTaxonomy.isNoise("Introduction")).isTrue();
        assertThat(SkillTaxonomy.isNoise("Quiz: module 1")).isTrue();
        assertThat(SkillTaxonomy.isNoise("Java Spring basics")).isFalse();
    }

    @Test
    void looksEnglishRejectsObviousNonEnglishTitles() {
        assertThat(SkillTaxonomy.looksEnglish("Docker fundamentals")).isTrue();
        assertThat(SkillTaxonomy.looksEnglish("Fundamentos de Java")).isFalse();
        assertThat(SkillTaxonomy.looksEnglish("Votre premier pas avec Scrum")).isFalse();
    }

    @Test
    void classifyMatchesSkillsAndIfcamDefault() {
        assertThat(SkillTaxonomy.classify("Docker and Kubernetes on AWS", "LINKEDIN"))
                .containsExactly("cloud");
        assertThat(SkillTaxonomy.classify("Power BI dashboards for analysts", null))
                .contains("data");
        assertThat(SkillTaxonomy.classify("Random compliance briefing", "IFCAM"))
                .containsExactly("ethics");
        assertThat(SkillTaxonomy.classify("Conflict of interest at work", "IFCAM"))
                .contains("ethics")
                .doesNotContain("comms");
    }

    @Test
    void hoursAndEstimate() {
        assertThat(SkillTaxonomy.hours("LINKEDIN", "Anything", BigDecimal.valueOf(2.5)))
                .isEqualTo(2.5);
        assertThat(SkillTaxonomy.hoursEstimated(BigDecimal.valueOf(1))).isFalse();
        assertThat(SkillTaxonomy.hoursEstimated(BigDecimal.ZERO)).isTrue();
        assertThat(SkillTaxonomy.hoursEstimated(null)).isTrue();
        assertThat(SkillTaxonomy.hours("LINKEDIN", "Role play: feedback", null)).isEqualTo(0.25);
        assertThat(SkillTaxonomy.hours("LINKEDIN", "Azure professional certificate", null))
                .isEqualTo(3.0);
        assertThat(SkillTaxonomy.hours("IFCAM", "Some course", null)).isEqualTo(0.75);
        assertThat(SkillTaxonomy.hours("LINKEDIN", "Spring boot essentials", null))
                .isEqualTo(1.25);
        assertThat(SkillTaxonomy.hours("LINKEDIN", null, null)).isEqualTo(1.25);
    }

    @Test
    void familyOfMapsJobTitles() {
        assertThat(SkillTaxonomy.familyOf(null)).isEqualTo("other");
        assertThat(SkillTaxonomy.familyOf("   ")).isEqualTo("other");
        assertThat(SkillTaxonomy.familyOf("Senior Developer")).isEqualTo("engineering");
        assertThat(SkillTaxonomy.familyOf("Data Engineer")).isEqualTo("data");
        assertThat(SkillTaxonomy.familyOf("QA automation tester")).isEqualTo("quality");
        assertThat(SkillTaxonomy.familyOf("DevOps engineer")).isEqualTo("operations");
        assertThat(SkillTaxonomy.familyOf("Project Manager")).isEqualTo("leadership");
        assertThat(SkillTaxonomy.familyOf("Business Analyst")).isEqualTo("business");
        assertThat(SkillTaxonomy.familyOf("HR Coordinator")).isEqualTo("support");
    }

    @Test
    void roleForPicksLongestSynonym() {
        Optional<SkillTaxonomy.Role> tech = SkillTaxonomy.roleFor("Grow into a tech lead this year");
        assertThat(tech).map(SkillTaxonomy.Role::id).contains("tech-lead");
        assertThat(SkillTaxonomy.roleFor("become a manager"))
                .map(SkillTaxonomy.Role::id)
                .contains("team-lead");
        assertThat(SkillTaxonomy.roleFor("learn cooking")).isEmpty();
    }

    @Test
    void skillsInDedupesFromGoal() {
        Set<String> skills = SkillTaxonomy.skillsIn("Docker, SQL and more Docker");
        assertThat(skills).containsExactlyInAnyOrder("cloud", "data");
    }
}
