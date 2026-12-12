package com.talentflow_api.ai.llm;

/** Used when no model is configured: every answer comes from the rule-based assistant. */
public final class DisabledGroundedLlm implements GroundedLlm {

    private final String reason;

    public DisabledGroundedLlm(String reason) {
        this.reason = reason;
    }

    @Override
    public String provider() {
        return "NONE";
    }

    @Override
    public String model() {
        return reason;
    }

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public Reply answer(String systemPrompt, String userMessage) {
        throw new LlmUnavailableException("No language model configured: " + reason, null);
    }
}
