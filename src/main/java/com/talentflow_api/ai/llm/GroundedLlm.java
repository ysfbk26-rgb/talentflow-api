package com.talentflow_api.ai.llm;

/**
 * A language model that writes an answer from a fixed list of facts. It never reads the database: the caller gathers
 * the facts, already scoped to the user's role, and validates what comes back.
 */
public interface GroundedLlm {

    /** What the model returned, before validation. */
    record Reply(String answer, java.util.List<String> citedFactIds, boolean insufficientFacts) {}

    /** The call failed or was declined; the caller falls back to the rule-based answer. */
    final class LlmUnavailableException extends RuntimeException {
        public LlmUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** Short provider name shown in the UI, e.g. CLAUDE. */
    String provider();

    /** Model id, e.g. claude-sonnet-5-5. */
    String model();

    /** False when no provider is configured (no key, or provider none). */
    boolean available();

    Reply answer(String systemPrompt, String userMessage);
}
