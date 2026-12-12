package com.talentflow_api.ai.llm;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class AiLlmConfigurationTest {

    private final AiLlmConfiguration configuration = new AiLlmConfiguration();

    @Test
    void groundedLlmFallsBackWhenProviderIsNotClaude() {
        GroundedLlm llm = configuration.groundedLlm("ollama", "llama", Duration.ofSeconds(5));
        assertThat(llm).isInstanceOf(DisabledGroundedLlm.class);
        assertThat(llm.provider()).isEqualTo("NONE");
        assertThat(llm.model()).contains("provider ollama");
    }

    @Test
    void groundedLlmTreatsBlankProviderAsDisabled() {
        GroundedLlm llm = configuration.groundedLlm(null, "ignored", Duration.ofSeconds(1));
        assertThat(llm).isInstanceOf(DisabledGroundedLlm.class);
        assertThat(llm.model()).contains("provider");
    }
}
