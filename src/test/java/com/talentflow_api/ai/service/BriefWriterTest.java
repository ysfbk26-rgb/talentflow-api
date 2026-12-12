package com.talentflow_api.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.talentflow_api.ai.llm.DisabledGroundedLlm;
import com.talentflow_api.ai.llm.GroundedLlm.Reply;
import com.talentflow_api.ai.service.BriefWriter.BriefDto;
import com.talentflow_api.ai.service.ForesightService.EmployeeRiskDto;
import com.talentflow_api.ai.service.ForesightService.ForesightDto;
import com.talentflow_api.ai.service.ForesightService.NextBestActionDto;
import com.talentflow_api.ai.service.ForesightService.PulseDto;
import com.talentflow_api.ai.service.ForesightService.RiskObligationDto;
import com.talentflow_api.ai.service.GroundedAnswererTest.FakeLlm;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BriefWriterTest {

    private static final LocalDate REF = LocalDate.of(2026, 6, 30);

    private static final List<String> RULES = List.of(
            "Here is your brief for Tuesday, 30 June.",
            "Compliance for your team is 71 percent, across 12 active people.",
            "2 people are likely to miss a deadline in the next 90 days.",
            "My suggestion: send the reminders now. Tap do it, and I will take care of it.");

    private static final CurrentUser MANAGER = new CurrentUser() {
        private final UUID id = UUID.randomUUID();

        @Override
        public UUID id() {
            return id;
        }

        @Override
        public String email() {
            return "manager@example.invalid";
        }

        @Override
        public AppRole role() {
            return AppRole.MANAGER;
        }
    };

    private static ForesightDto foresight() {
        Map<String, Long> levels = new LinkedHashMap<>();
        levels.put("OVERDUE", 0L);
        levels.put("HIGH", 2L);
        levels.put("MEDIUM", 1L);
        levels.put("LOW", 3L);
        EmployeeRiskDto risk = new EmployeeRiskDto(
                UUID.randomUUID(),
                "Diana Ferreira",
                "BU-1",
                71,
                "HIGH",
                List.of("\"AML basics\" is due in 30 days.", "Only 20% done.", "No learning activity in 40 days."),
                40,
                REF.minusDays(40),
                1,
                new RiskObligationDto(
                        UUID.randomUUID(),
                        "AML basics",
                        "IFCAM",
                        REF.plusDays(30),
                        30,
                        BigDecimal.valueOf(20),
                        "AT_RISK"));
        return new ForesightDto(
                "TEAM",
                "MANAGER",
                REF,
                new NextBestActionDto(
                        "Remind 2 people",
                        "They are likely to miss a deadline.",
                        "warn",
                        "NUDGE",
                        "Send reminders",
                        null,
                        null,
                        null,
                        2),
                new PulseDto(12, new BigDecimal("71.43"), 8, 3, 1, BigDecimal.TEN, BigDecimal.ONE, null, null),
                levels,
                List.of(risk),
                RULES,
                "method",
                Instant.now());
    }

    private static BriefWriter writer(FakeLlm llm) {
        ForesightService foresight = mock(ForesightService.class);
        when(foresight.foresight(any())).thenReturn(foresight());
        return new BriefWriter(foresight, new GroundedAnswerer(llm));
    }

    @Test
    void claudeWritesTheBriefFromTheFoundationFacts() {
        FakeLlm llm = new FakeLlm(new Reply(
                "Two people on your team are likely to miss a deadline. Diana Ferreira is the most urgent: "
                        + "AML basics is due in 30 days and only 20 percent done. Your team is at 71 percent. "
                        + "Tap do it, and I will send the reminders.",
                List.of("F1", "F3", "F11"),
                false));

        BriefDto b = writer(llm).brief(MANAGER);

        assertThat(b.grounding().engine()).isEqualTo("CLAUDE");
        assertThat(b.sentences()).hasSize(4).last().isEqualTo("Tap do it, and I will send the reminders.");
        assertThat(llm.prompts.get(1))
                .contains("[S1] SUMMARY")
                .contains("Compliance rate | 71 percent")
                .contains("Diana Ferreira | HIGH, score 71")
                .contains(BriefWriter.REQUEST);
        assertThat(llm.prompts.getFirst()).contains("NUDGE").contains("never the percent sign");
    }

    @Test
    void aSecondRequestWithTheSameFactsIsServedFromTheCache() {
        FakeLlm llm = new FakeLlm(new Reply("Your team is at 71 percent. Tap do it.", List.of("F3"), false));
        BriefWriter w = writer(llm);

        w.brief(MANAGER);
        w.brief(MANAGER);

        assertThat(llm.prompts).hasSize(2); // one call: system prompt + user message
    }

    @Test
    void aNumberThatIsNotInTheFactsFallsBackToTheRuleBasedBrief() {
        FakeLlm llm = new FakeLlm(new Reply("Your team is at 75 percent.", List.of("F3"), false));

        BriefDto b = writer(llm).brief(MANAGER);

        assertThat(b.sentences()).isEqualTo(RULES);
        assertThat(b.grounding().engine()).isEqualTo("RULES");
        assertThat(b.grounding().fallbackReason()).contains("75");
    }

    @Test
    void anUnknownCitationFallsBackToTheRuleBasedBrief() {
        FakeLlm llm = new FakeLlm(new Reply("Your team is at 71 percent.", List.of("F99"), false));

        BriefDto b = writer(llm).brief(MANAGER);

        assertThat(b.sentences()).isEqualTo(RULES);
        assertThat(b.grounding().fallbackReason()).contains("F99");
    }

    @Test
    void withoutAModelTheRuleBasedBriefIsUsed() {
        ForesightService foresight = mock(ForesightService.class);
        when(foresight.foresight(any())).thenReturn(foresight());
        BriefWriter w =
                new BriefWriter(foresight, new GroundedAnswerer(new DisabledGroundedLlm("no ANTHROPIC_API_KEY")));

        BriefDto b = w.brief(MANAGER);

        assertThat(b.sentences()).isEqualTo(RULES);
        assertThat(b.grounding().engine()).isEqualTo("RULES");
    }

    @Test
    void splitsTheTextIntoCaptionSentences() {
        assertThat(BriefWriter.sentences("- One thing first.\n- Then this! And a question? Done"))
                .containsExactly("One thing first.", "Then this!", "And a question?", "Done");
    }
}
