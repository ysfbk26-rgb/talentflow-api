package com.talentflow_api.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.talentflow_api.ai.llm.DisabledGroundedLlm;
import com.talentflow_api.ai.llm.GroundedLlm;
import com.talentflow_api.ai.llm.GroundedLlm.LlmUnavailableException;
import com.talentflow_api.ai.service.AiAssistantService.Citation;
import com.talentflow_api.ai.service.GroundedAnswerer.Source;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class GroundedAnswererTest {

    private static final LocalDate REF = LocalDate.of(2026, 6, 30);

    private static final List<Source> SOURCES = List.of(new Source(
            "MY_PENDING_MANDATORY",
            "You have 2 incomplete mandatory training obligation(s) as of 2026-06-30.",
            List.of(
                    new Citation("OBLIGATION", "o-1", "Anti-money laundering (AML-01)", "AT_RISK due 2026-07-10"),
                    new Citation("OBLIGATION", "o-2", "GDPR basics (GDPR-02)", "NON_COMPLIANT due 2026-05-01"))));

    /** Scripted model: returns a fixed reply and records the prompt it was given. */
    static final class FakeLlm implements GroundedLlm {
        final List<String> prompts = new ArrayList<>();
        Reply reply;

        FakeLlm(Reply reply) {
            this.reply = reply;
        }

        @Override
        public String provider() {
            return "CLAUDE";
        }

        @Override
        public String model() {
            return "claude-sonnet-5-5";
        }

        @Override
        public boolean available() {
            return true;
        }

        @Override
        public Reply answer(String systemPrompt, String userMessage) {
            prompts.add(systemPrompt);
            prompts.add(userMessage);
            return reply;
        }
    }

    @Test
    void numbersFactsAndSendsThemWithTheQuestion() {
        FakeLlm llm =
                new FakeLlm(new GroundedLlm.Reply("GDPR basics is overdue since 2026-05-01.", List.of("F2"), false));
        new GroundedAnswerer(llm).answer("What should I do first?", "EMPLOYEE", "SELF", REF, SOURCES);

        assertThat(llm.prompts.get(0))
                .contains("Answer ONLY from the numbered facts")
                .contains("2026-06-30");
        assertThat(llm.prompts.get(1))
                .contains("[S1] SUMMARY | My pending mandatory")
                .contains("[F1] OBLIGATION | Anti-money laundering (AML-01) | AT_RISK due 2026-07-10 | record o-1")
                .contains("[F2] OBLIGATION | GDPR basics")
                .contains("<question>\nWhat should I do first?\n</question>");
    }

    @Test
    void mapsCitedFactsBackToRecordsAndStripsInlineIds() {
        FakeLlm llm = new FakeLlm(new GroundedLlm.Reply(
                "Start with GDPR basics [F2], it is overdue. Then AML [F1, S1].", List.of("F2", "[F1]", "s1"), false));
        GroundedAnswerer.Result r = new GroundedAnswerer(llm).answer("What first?", "EMPLOYEE", "SELF", REF, SOURCES);

        assertThat(r.answer()).isEqualTo("Start with GDPR basics, it is overdue. Then AML.");
        assertThat(r.citations())
                .extracting(Citation::type, Citation::id)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("OBLIGATION", "o-2"),
                        org.assertj.core.groups.Tuple.tuple("OBLIGATION", "o-1"),
                        org.assertj.core.groups.Tuple.tuple("SUMMARY", "S1"));
        assertThat(r.grounding().engine()).isEqualTo("CLAUDE");
        assertThat(r.grounding().model()).isEqualTo("claude-sonnet-5-5");
        assertThat(r.grounding().facts()).hasSize(3);
        assertThat(r.grounding().citedFactIds()).containsExactly("F2", "F1", "S1");
        assertThat(r.grounding().unverifiedNumbers()).isEmpty();
    }

    @Test
    void rejectsACitationThatWasNotGiven() {
        FakeLlm llm = new FakeLlm(new GroundedLlm.Reply("You are fine.", List.of("F2", "F9"), false));
        assertThatThrownBy(() -> new GroundedAnswerer(llm).answer("q", "EMPLOYEE", "SELF", REF, SOURCES))
                .isInstanceOf(LlmUnavailableException.class)
                .hasMessageContaining("F9");
    }

    @Test
    void rejectsAnAnswerThatCitesNothing() {
        FakeLlm llm = new FakeLlm(new GroundedLlm.Reply("You are fine.", List.of(), false));
        assertThatThrownBy(() -> new GroundedAnswerer(llm).answer("q", "EMPLOYEE", "SELF", REF, SOURCES))
                .isInstanceOf(LlmUnavailableException.class);
    }

    @Test
    void acceptsAnHonestIDontKnow() {
        FakeLlm llm = new FakeLlm(new GroundedLlm.Reply("I don't know that from the data I can see.", List.of(), true));
        GroundedAnswerer.Result r = new GroundedAnswerer(llm).answer("q", "EMPLOYEE", "SELF", REF, SOURCES);
        assertThat(r.insufficientFacts()).isTrue();
        assertThat(r.citations()).isEmpty();
    }

    @Test
    void flagsNumbersThatAreNotInTheFacts() {
        FakeLlm llm = new FakeLlm(new GroundedLlm.Reply("You have 2 open items, 7 hours left.", List.of("S1"), false));
        GroundedAnswerer.Result r = new GroundedAnswerer(llm).answer("q", "EMPLOYEE", "SELF", REF, SOURCES);
        assertThat(r.grounding().unverifiedNumbers()).containsExactly("7");
    }

    @Test
    void fallsBackWhenNoModelOrNoFacts() {
        assertThatThrownBy(() -> new GroundedAnswerer(new DisabledGroundedLlm("no ANTHROPIC_API_KEY"))
                        .answer("q", "EMPLOYEE", "SELF", REF, SOURCES))
                .isInstanceOf(LlmUnavailableException.class);
        FakeLlm llm = new FakeLlm(null);
        assertThatThrownBy(() -> new GroundedAnswerer(llm).answer("q", "EMPLOYEE", "SELF", REF, List.of()))
                .isInstanceOf(LlmUnavailableException.class);
        assertThat(llm.prompts).isEmpty();
    }
}
