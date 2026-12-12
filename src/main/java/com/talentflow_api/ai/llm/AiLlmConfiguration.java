package com.talentflow_api.ai.llm;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import java.time.Duration;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Picks the assistant's language model from app.ai.provider. The key comes only from the ANTHROPIC_API_KEY environment
 * variable; without it the assistant keeps its rule-based answers. Another provider (e.g. Ollama) is one more case
 * here.
 */
@Configuration
public class AiLlmConfiguration {

    private static final Logger log = LoggerFactory.getLogger(AiLlmConfiguration.class);

    @Bean
    GroundedLlm groundedLlm(
            @Value("${app.ai.provider:claude}") String provider,
            @Value("${app.ai.model:claude-sonnet-5-5}") String model,
            @Value("${app.ai.timeout:PT20S}") Duration timeout) {
        String p = provider == null ? "" : provider.strip().toLowerCase(Locale.ROOT);
        if (!"claude".equals(p)) {
            log.info("AI assistant: provider '{}' -> rule-based answers only", p);
            return new DisabledGroundedLlm("provider " + p);
        }
        String key = System.getenv("ANTHROPIC_API_KEY");
        if (key == null || key.isBlank()) {
            log.info("AI assistant: ANTHROPIC_API_KEY not set -> rule-based answers only");
            return new DisabledGroundedLlm("no ANTHROPIC_API_KEY");
        }
        AnthropicClient client = AnthropicOkHttpClient.builder()
                .fromEnv()
                .timeout(timeout)
                .maxRetries(0)
                .build();
        log.info("AI assistant: Claude ({}) with rule-based fallback", model);
        return new ClaudeGroundedLlm(client, model);
    }
}
