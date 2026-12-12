package com.talentflow_api.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentflow_api.ai.llm.DisabledGroundedLlm;
import com.talentflow_api.ai.llm.GroundedLlm.Reply;
import com.talentflow_api.ai.service.AiAssistantService.Citation;
import com.talentflow_api.ai.service.CareerGoalReader.Match;
import com.talentflow_api.ai.service.CareerGoalReader.Story;
import com.talentflow_api.ai.service.GroundedAnswererTest.FakeLlm;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class CareerGoalReaderTest {

    private static final LocalDate REF = LocalDate.of(2026, 3, 1);

    private static final List<String> RULE_STORY = List.of(
            "From Developer to Tech Lead. You are 20% ready today and about 65% after this route.",
            "The route focuses on leadership and delivery, the skills Tech Leads need most that you trained least.");

    private static final List<Citation> FACTS = List.of(
            new Citation("PERSON", null, "Who", "the user themself"),
            new Citation("ROUTE", null, "Target", "Tech Lead"),
            new Citation("ROUTE", null, "Readiness today", "20 percent"),
            new Citation("ROUTE", null, "Readiness after the route", "65 percent"),
            new Citation("ROUTE", null, "Total learning time", "6 hours"),
            new Citation("COURSE", "c-1", "Step 1 (foundation)", "Leading teams, LinkedIn Learning, 1 hour"));

    private static int factFor(String roleId) {
        List<SkillTaxonomy.Role> roles = SkillTaxonomy.ROLES;
        for (int i = 0; i < roles.size(); i++) {
            if (roles.get(i).id().equals(roleId)) {
                return i + 1;
            }
        }
        throw new IllegalArgumentException(roleId);
    }

    @Test
    void claudeMapsAVagueGoalToOneOfTheBlueprints() {
        FakeLlm llm = new FakeLlm(new Reply("data-engineer", List.of("F" + factFor("data-engineer")), false));

        Match m = new CareerGoalReader(new GroundedAnswerer(llm))
                .match("Je veux travailler avec des pipelines de données dans le cloud", REF);

        assertThat(m.by()).isEqualTo("CLAUDE");
        assertThat(m.role().id()).isEqualTo("data-engineer");
        assertThat(llm.prompts.get(1))
                .contains("Data Engineer | id data-engineer")
                .contains("pipelines");
    }

    @Test
    void anAnswerOutsideTheListFallsBackToKeywords() {
        FakeLlm llm = new FakeLlm(new Reply("chief-wizard", List.of("F1"), false));

        Match m = new CareerGoalReader(new GroundedAnswerer(llm)).match("I want to become a team lead", REF);

        assertThat(m.by()).isEqualTo("KEYWORDS");
        assertThat(m.role().id()).isEqualTo("team-lead");
        assertThat(m.note()).contains("not in the list");
    }

    @Test
    void noFittingRoleAndNoKeywordGivesNone() {
        FakeLlm llm = new FakeLlm(new Reply("none", List.of(), true));

        Match m = new CareerGoalReader(new GroundedAnswerer(llm)).match("I like Docker", REF);

        assertThat(m.by()).isEqualTo("NONE");
        assertThat(m.role()).isNull();
    }

    @Test
    void theSameGoalIsReadOnce() {
        FakeLlm llm = new FakeLlm(new Reply("architect", List.of("F" + factFor("architect")), false));
        CareerGoalReader reader = new CareerGoalReader(new GroundedAnswerer(llm));

        reader.match("Design whole systems", REF);
        reader.match("  design whole systems ", REF);

        assertThat(llm.prompts).hasSize(2);
    }

    @Test
    void claudeWritesTheStoryFromTheComputedRoute() {
        FakeLlm llm = new FakeLlm(new Reply(
                "You are 20 percent of the way to Tech Lead today. This route takes you to 65 percent in 6 hours."
                        + " Start with Leading teams on LinkedIn Learning.",
                List.of("F2", "F3", "F4", "F5", "F6"),
                false));

        Story s = new CareerGoalReader(new GroundedAnswerer(llm)).story(RULE_STORY, FACTS, true, REF);

        assertThat(s.grounding().engine()).isEqualTo("CLAUDE");
        assertThat(s.sentences()).hasSize(3);
        assertThat(llm.prompts.getFirst()).contains("Speak to the person as \"you\"");
    }

    @Test
    void anInventedNumberBringsBackTheRuleStory() {
        FakeLlm llm = new FakeLlm(new Reply("You will be 90 percent ready.", List.of("F4"), false));

        Story s = new CareerGoalReader(new GroundedAnswerer(llm)).story(RULE_STORY, FACTS, true, REF);

        assertThat(s.sentences()).isEqualTo(RULE_STORY);
        assertThat(s.grounding().fallbackReason()).contains("90");
        assertThat(s.grounding().facts()).isNotEmpty();
    }

    @Test
    void withoutAModelKeywordsAndTheRuleStoryAreUsed() {
        CareerGoalReader reader = new CareerGoalReader(new GroundedAnswerer(new DisabledGroundedLlm("no key")));

        assertThat(reader.match("I want to become a tech lead", REF).by()).isEqualTo("KEYWORDS");
        assertThat(reader.story(RULE_STORY, FACTS, false, REF).sentences()).isEqualTo(RULE_STORY);
    }
}
