package com.talentflow_api.ai.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the real SDK against a local mock of the Messages API: no key and no network needed. */
class ClaudeGroundedLlmTest {

    private HttpServer server;
    private final AtomicReference<String> requestBody = new AtomicReference<>();
    private final AtomicReference<String> response = new AtomicReference<>();
    private final AtomicReference<Integer> status = new AtomicReference<>(200);

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] out = response.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("content-type", "application/json");
            exchange.sendResponseHeaders(status.get(), out.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(out);
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private ClaudeGroundedLlm llm() {
        AnthropicClient client = AnthropicOkHttpClient.builder()
                .apiKey("test-key-not-real")
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                .timeout(Duration.ofSeconds(5))
                .maxRetries(0)
                .build();
        return new ClaudeGroundedLlm(client, "claude-sonnet-5-5");
    }

    private static String message(String stopReason, String text) {
        return """
                {"id":"msg_test","type":"message","role":"assistant","model":"claude-sonnet-5-5",
                 "content":[{"type":"text","text":%s}],
                 "stop_reason":"%s","stop_sequence":null,
                 "usage":{"input_tokens":10,"output_tokens":20}}
                """.formatted(
                com.fasterxml.jackson.databind.node.TextNode.valueOf(text).toString(), stopReason);
    }

    @Test
    void sendsStructuredRequestAndParsesReply() {
        response.set(message(
                "end_turn",
                "{\"answer\":\"Start with GDPR basics.\",\"citedFactIds\":[\"F2\"],\"insufficientFacts\":false}"));

        GroundedLlm.Reply reply = llm().answer("SYSTEM RULES", "<facts>[F2] ...</facts>");

        assertThat(reply.answer()).isEqualTo("Start with GDPR basics.");
        assertThat(reply.citedFactIds()).containsExactly("F2");
        assertThat(reply.insufficientFacts()).isFalse();
        assertThat(requestBody.get())
                .contains("\"model\":\"claude-sonnet-5-5\"")
                .contains("SYSTEM RULES")
                .contains("\"effort\":\"low\"")
                .contains("json_schema")
                .contains("citedFactIds");
    }

    @Test
    void refusalOrErrorBecomesUnavailable() {
        response.set(message("refusal", "{}"));
        assertThatThrownBy(() -> llm().answer("s", "u")).isInstanceOf(GroundedLlm.LlmUnavailableException.class);

        status.set(401);
        response.set(
                "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\",\"message\":\"invalid x-api-key\"}}");
        assertThatThrownBy(() -> llm().answer("s", "u")).isInstanceOf(GroundedLlm.LlmUnavailableException.class);
    }
}
