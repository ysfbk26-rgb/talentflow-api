package com.talentflow_api.ai.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.talentflow_api.ai.llm.GroundedLlm.LlmUnavailableException;
import org.junit.jupiter.api.Test;

class DisabledGroundedLlmTest {

    @Test
    void reportsItselfUnavailableAndRefusesToAnswer() {
        DisabledGroundedLlm llm = new DisabledGroundedLlm("no api key");
        assertThat(llm.provider()).isEqualTo("NONE");
        assertThat(llm.model()).isEqualTo("no api key");
        assertThat(llm.available()).isFalse();
        assertThatThrownBy(() -> llm.answer("system", "user"))
                .isInstanceOf(LlmUnavailableException.class)
                .hasMessageContaining("no api key");
    }
}
