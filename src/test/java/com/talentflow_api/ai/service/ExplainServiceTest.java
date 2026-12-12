package com.talentflow_api.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.talentflow_api.ai.llm.DisabledGroundedLlm;
import com.talentflow_api.ai.llm.GroundedLlm;
import com.talentflow_api.ai.llm.GroundedLlm.Reply;
import com.talentflow_api.ai.service.AiAssistantService.AiAnswerDto;
import com.talentflow_api.ai.service.ForesightService.EmployeeRiskDto;
import com.talentflow_api.ai.service.ForesightService.ForesightDto;
import com.talentflow_api.ai.service.ForesightService.NextBestActionDto;
import com.talentflow_api.ai.service.ForesightService.PulseDto;
import com.talentflow_api.ai.service.ForesightService.RiskObligationDto;
import com.talentflow_api.ai.service.ForesightTimelineService.TimelineDto;
import com.talentflow_api.ai.service.ForesightTimelineService.TimelinePointDto;
import com.talentflow_api.ai.service.GroundedAnswererTest.FakeLlm;
import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.compliance.service.ComplianceEngineService;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeScope;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ExplainServiceTest {

    private static final LocalDate REF = LocalDate.of(2026, 6, 30);
    private static final UUID DIANA = UUID.randomUUID();
    private static final UUID BRUNO = UUID.randomUUID();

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

    /** Due in 30 days, 20% done, 40 days idle: 30 + 24 + 17 = 71, HIGH. */
    private static EmployeeRiskDto diana() {
        return new EmployeeRiskDto(
                DIANA,
                "Diana Ferreira",
                "BU-1",
                71,
                "HIGH",
                List.of("\"AML basics\" is due in 30 days.", "Only 20% done.", "No learning activity in 40 days."),
                40,
                REF.minusDays(40),
                2,
                new RiskObligationDto(
                        UUID.randomUUID(),
                        "AML basics",
                        "IFCAM",
                        REF.plusDays(30),
                        30,
                        BigDecimal.valueOf(20),
                        "AT_RISK"));
    }

    private static EmployeeRiskDto bruno() {
        return new EmployeeRiskDto(
                BRUNO,
                "Bruno Lima",
                "BU-2",
                100,
                "OVERDUE",
                List.of("\"GDPR\" was due 5 days ago.", "Not started yet.", "No learning activity on record."),
                null,
                null,
                1,
                new RiskObligationDto(
                        UUID.randomUUID(), "GDPR", "IFCAM", REF.minusDays(5), -5, BigDecimal.ZERO, "NON_COMPLIANT"));
    }

    private static ForesightDto foresight() {
        Map<String, Long> levels = new LinkedHashMap<>();
        levels.put("OVERDUE", 1L);
        levels.put("HIGH", 1L);
        levels.put("MEDIUM", 0L);
        levels.put("LOW", 0L);
        return new ForesightDto(
                "TEAM",
                "MANAGER",
                REF,
                new NextBestActionDto(
                        "Remind 1 person likely to miss a deadline",
                        "Diana Ferreira is the most urgent.",
                        "warn",
                        "NUDGE",
                        "Send reminders",
                        null,
                        null,
                        null,
                        1),
                new PulseDto(12, new BigDecimal("75.00"), 9, 2, 1, BigDecimal.TEN, new BigDecimal("2.47"), null, null),
                levels,
                List.of(bruno(), diana()),
                List.of("Brief."),
                "method",
                Instant.now());
    }

    private static TimelineDto timeline() {
        return new TimelineDto(
                "TEAM",
                REF,
                12,
                List.of(
                        new TimelinePointDto(0, REF, new BigDecimal("75.0000"), new BigDecimal("75.0000"), 1, 1, 0),
                        new TimelinePointDto(
                                30, REF.plusDays(30), new BigDecimal("68.4000"), new BigDecimal("77.9000"), 2, 1, 1),
                        new TimelinePointDto(
                                90, REF.plusDays(90), new BigDecimal("61.6000"), new BigDecimal("72.2000"), 3, 2, 2)),
                "method",
                "If everyone is reminded today: 40% fewer missed deadlines, and 30% of overdue people catch up"
                        + " within 30 days. These are planning assumptions, not measured results.");
    }

    private static ExplainService service(GroundedLlm llm) {
        ForesightService foresight = mock(ForesightService.class);
        when(foresight.foresight(any())).thenReturn(foresight());
        when(foresight.risks(any(), any(), eq(REF))).thenReturn(List.of(bruno(), diana()));
        ForesightTimelineService timeline = mock(ForesightTimelineService.class);
        when(timeline.timeline(any())).thenReturn(timeline());
        EmployeeAccessPolicy access = mock(EmployeeAccessPolicy.class);
        when(access.scopeFor(any())).thenReturn(new EmployeeScope.Team(UUID.randomUUID()));
        BusinessParameterService params = mock(BusinessParameterService.class);
        when(params.referenceDate()).thenReturn(REF);
        return new ExplainService(
                foresight, timeline, new GroundedAnswerer(llm), access, params, mock(ComplianceEngineService.class));
    }

    @Test
    void splitsTheScoreIntoItsThreeParts() {
        ExplainService.Parts p = ExplainService.parts(diana());
        assertThat(p).isEqualTo(new ExplainService.Parts(30, 24, 17));
        assertThat(ExplainService.whyRules(diana()))
                .contains("scores 71 out of 100")
                .contains("30 of 45 points")
                .contains("24 of 30 points")
                .contains("17 of 25 points")
                .contains("deadline is getting close");
        assertThat(ExplainService.whyRules(bruno())).contains("maximum of 100");
    }

    @Test
    void claudeExplainsTheScoreFromItsInputs() {
        FakeLlm llm = new FakeLlm(new Reply(
                "Diana Ferreira scores 71 out of 100. The deadline is the biggest part: 30 days left gives 30 of 45"
                        + " points. Starting to learn again would lower it fastest, since 40 days without learning add 17.",
                List.of("F2", "F5", "F9", "F11", "F7"),
                false));

        AiAnswerDto a = service(llm).why(MANAGER, DIANA);

        assertThat(a.grounding().engine()).isEqualTo("CLAUDE");
        assertThat(a.intent()).isEqualTo(ExplainService.WHY_INTENT);
        assertThat(a.question()).isEqualTo("Why is Diana Ferreira at this level?");
        assertThat(a.citations()).hasSize(5);
        assertThat(llm.prompts.get(1))
                .contains("Deadline pressure | 30 of 45 points")
                .contains("[S1] SUMMARY");
    }

    @Test
    void aPersonOutsideTheCallersRiskListIsNotFound() {
        ExplainService s = service(new FakeLlm(new Reply("x", List.of(), true)));
        UUID stranger = UUID.randomUUID();
        assertThatThrownBy(() -> s.why(MANAGER, stranger)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void anInventedNumberShowsTheRuleExplanationWithItsFacts() {
        FakeLlm llm = new FakeLlm(new Reply("Diana Ferreira scores 85 out of 100.", List.of("F2"), false));

        AiAnswerDto a = service(llm).why(MANAGER, DIANA);

        assertThat(a.answer()).isEqualTo(ExplainService.whyRules(diana()));
        assertThat(a.grounding().engine()).isEqualTo("RULES");
        assertThat(a.grounding().fallbackReason()).contains("85");
        assertThat(a.grounding().facts()).isNotEmpty();
    }

    @Test
    void claudeWritesTheThreeLineExecutiveSummary() {
        String text = "Compliance: 75 percent of 12 people are compliant, with 2 at risk.\n"
                + "Risks: 1 person is likely to miss a deadline and compliance is expected at 62 percent in 90 days.\n"
                + "Actions: remind the people at risk today; that lifts the 90-day forecast to 72 percent.";
        FakeLlm llm = new FakeLlm(new Reply(text, List.of("F2", "F4", "F8", "F13", "F14", "F16"), false));

        AiAnswerDto a = service(llm).executiveSummary(MANAGER);

        assertThat(a.grounding().engine()).isEqualTo("CLAUDE");
        assertThat(a.answer().split("\n")).hasSize(3);
        assertThat(llm.prompts.get(1))
                .contains("Expected compliance in 90 days, no action | 62 percent")
                .contains("if everyone at risk is reminded today | 72 percent");
    }

    @Test
    void aSummaryInTheWrongShapeFallsBackToTheRuleLines() {
        FakeLlm llm = new FakeLlm(new Reply("Compliance is 75 percent.", List.of("F2"), false));

        AiAnswerDto a = service(llm).executiveSummary(MANAGER);

        assertThat(a.grounding().engine()).isEqualTo("RULES");
        assertThat(a.answer().split("\n"))
                .hasSize(3)
                .satisfies(l -> assertThat(l[0]).startsWith("Compliance: 75 percent of 12 people"))
                .satisfies(l -> assertThat(l[1]).contains("expected at 62 percent in 90 days"))
                .satisfies(l -> assertThat(l[2]).contains("lifts the 90-day forecast to 72 percent"));
    }

    @Test
    void withoutAModelBothUseTheRuleText() {
        ExplainService s = service(new DisabledGroundedLlm("no ANTHROPIC_API_KEY"));

        assertThat(s.why(MANAGER, BRUNO).answer()).contains("maximum of 100");
        assertThat(s.executiveSummary(MANAGER).grounding().fallbackReason()).isEqualTo("no ANTHROPIC_API_KEY");
    }
}
