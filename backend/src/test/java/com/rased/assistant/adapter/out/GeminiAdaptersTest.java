package com.rased.assistant.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rased.assistant.domain.Completion;
import com.rased.assistant.domain.ModelUnavailableException;
import com.rased.assistant.domain.Prompt;
import java.io.IOException;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Gemini adapters against a stub of the Gemini API. */
class GeminiAdaptersTest {

    private static final String GENERATE = "/v1beta/models/gemini-2.5-flash:generateContent";

    private final JsonMapper json = JsonMapper.builder().build();
    private StubModelServer gemini;

    @BeforeEach
    void start() throws IOException {
        gemini = new StubModelServer();
    }

    @AfterEach
    void stop() {
        gemini.close();
    }

    private GeminiAssistant chat() {
        return new GeminiAssistant(gemini.uri(), "gemini-2.5-flash", "test-key", Duration.ofSeconds(2), json);
    }

    @Test
    void sendsInstructionsSeparatelyAndTheKeyInAHeader() {
        gemini.reply(GENERATE, 200, """
                {"candidates":[{"content":{"parts":[{"text":"Held "},{"text":"because [1]."}]},
                  "finishReason":"STOP"}],
                 "usageMetadata":{"promptTokenCount":700,"candidatesTokenCount":12},
                 "modelVersion":"gemini-2.5-flash-002"}""");

        Completion c = chat().complete(new Prompt("Rules.", "Question.", 256));

        assertThat(c.text()).isEqualTo("Held because [1].");
        assertThat(c.modelVersion()).isEqualTo("gemini:gemini-2.5-flash-002");
        assertThat(c.totalTokens()).isEqualTo(712);
        var call = gemini.last(GENERATE);
        assertThat(call.headers().get("X-goog-api-key")).containsExactly("test-key");
        JsonNode sent = json.readTree(call.body());
        assertThat(sent.path("systemInstruction")
                        .path("parts")
                        .path(0)
                        .path("text")
                        .asString())
                .isEqualTo("Rules.");
        assertThat(sent.path("contents")
                        .path(0)
                        .path("parts")
                        .path(0)
                        .path("text")
                        .asString())
                .isEqualTo("Question.");
        assertThat(sent.path("generationConfig").path("maxOutputTokens").asInt())
                .isEqualTo(256);
    }

    @Test
    void quotaReachedIsUnavailable() {
        gemini.reply(GENERATE, 429, "{\"error\":{\"status\":\"RESOURCE_EXHAUSTED\"}}");

        assertThatThrownBy(() -> chat().complete(new Prompt("s", "u", 10)))
                .isInstanceOf(ModelUnavailableException.class)
                .hasMessageContaining("quota");
    }

    @Test
    void aBlockedAnswerWithoutTextIsUnavailable() {
        gemini.reply(GENERATE, 200, "{\"candidates\":[{\"finishReason\":\"SAFETY\"}]}");

        assertThatThrownBy(() -> chat().complete(new Prompt("s", "u", 10)))
                .isInstanceOf(ModelUnavailableException.class)
                .hasMessageContaining("SAFETY");
    }

    @Test
    void embedsWithTheConfiguredLength() {
        gemini.reply("/v1beta/models/gemini-embedding-001:embedContent", 200, "{\"embedding\":{\"values\":[1,2]}}");
        var embedder =
                new GeminiEmbedder(gemini.uri(), "gemini-embedding-001", "test-key", 2, Duration.ofSeconds(2), json);

        assertThat(embedder.embed("x")).containsExactly(1f, 2f);
        assertThat(embedder.modelVersion()).isEqualTo("gemini:gemini-embedding-001/2");
        JsonNode sent = json.readTree(
                gemini.last("/v1beta/models/gemini-embedding-001:embedContent").body());
        assertThat(sent.path("outputDimensionality").asInt()).isEqualTo(2);
    }

    @Test
    void theKeyIsNeverPrinted() {
        var g = new AssistantProperties.Gemini(gemini.uri(), "secret-123", "m", "e");

        assertThat(g.toString()).doesNotContain("secret-123");
    }
}
