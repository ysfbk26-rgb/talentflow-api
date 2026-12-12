package com.talentflow_api.ai.llm;

import com.anthropic.client.AnthropicClient;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.anthropic.models.messages.StructuredOutputConfig;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Claude through Anthropic's official Java SDK. The API key is read by the SDK from the ANTHROPIC_API_KEY environment
 * variable only. Structured output keeps the reply to {answer, citedFactIds, insufficientFacts}.
 */
public final class ClaudeGroundedLlm implements GroundedLlm {

    private static final Logger log = LoggerFactory.getLogger(ClaudeGroundedLlm.class);

    /** JSON shape Claude must return. */
    public record ClaudeReply(
            @JsonPropertyDescription("The answer for the user, plain text, at most about 120 words.")
            String answer,

            @JsonPropertyDescription("Ids of the facts the answer relies on, such as F3. Only ids from the list.")
            List<String> citedFactIds,

            @JsonPropertyDescription("True when the facts do not contain the answer.")
            boolean insufficientFacts) {}

    private final AnthropicClient client;
    private final String model;

    public ClaudeGroundedLlm(AnthropicClient client, String model) {
        this.client = client;
        this.model = model;
    }

    @Override
    public String provider() {
        return "CLAUDE";
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public Reply answer(String systemPrompt, String userMessage) {
        StructuredMessageCreateParams<ClaudeReply> params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(4000L)
                .system(systemPrompt)
                .addUserMessage(userMessage)
                // Low effort keeps live answers fast; the facts are small and the task is narrow.
                .outputConfig(StructuredOutputConfig.<ClaudeReply>builder()
                        .format(ClaudeReply.class)
                        .effort(OutputConfig.Effort.LOW)
                        .build())
                .build();
        try {
            StructuredMessage<ClaudeReply> message = client.messages().create(params);
            Optional<StopReason> stop = message.stopReason();
            if (stop.isPresent() && !StopReason.END_TURN.equals(stop.get())) {
                throw new LlmUnavailableException("Claude stopped with " + stop.get(), null);
            }
            ClaudeReply reply = message.content().stream()
                    .flatMap(block -> block.text().stream())
                    .map(text -> text.text())
                    .findFirst()
                    .orElseThrow(() -> new LlmUnavailableException("Claude returned no text", null));
            return new Reply(
                    reply.answer(),
                    reply.citedFactIds() == null ? List.of() : reply.citedFactIds(),
                    reply.insufficientFacts());
        } catch (LlmUnavailableException e) {
            throw e;
        } catch (AnthropicException e) {
            log.warn("Claude call failed ({}), using rule-based answer", typeName(e));
            throw new LlmUnavailableException("Claude call failed", e);
        } catch (RuntimeException e) {
            log.warn("Claude reply unusable ({}), using rule-based answer", typeName(e));
            throw new LlmUnavailableException("Claude reply unusable", e);
        }
    }

    /** Simple class name of a failure for logging; never dereferences a null throwable. */
    private static String typeName(Throwable failure) {
        return failure == null ? "unknown" : failure.getClass().getSimpleName();
    }
}
