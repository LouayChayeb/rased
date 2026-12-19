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

/** Ollama chat and embedding adapters against a stub of Ollama's HTTP API. */
class OllamaAdaptersTest {

    private static final String TAGS = """
            {"models":[
              {"name":"llama3.2:3b","digest":"a80c4f17acd55265feec403c7aef86be0c25983ab279d83f3bcd3abbcb5b8b72"},
              {"name":"nomic-embed-text:latest","digest":"sha256:0a109f422b47e3a30ba2b10eca18548e944e8a23073ee3f3e947efcf3c45e59f"}]}""";

    private final JsonMapper json = JsonMapper.builder().build();
    private StubModelServer ollama;

    @BeforeEach
    void start() throws IOException {
        ollama = new StubModelServer().reply("/api/tags", 200, TAGS);
    }

    @AfterEach
    void stop() {
        ollama.close();
    }

    private OllamaAssistant chat(String pinned) {
        return new OllamaAssistant(ollama.uri(), "llama3.2:3b", pinned, Duration.ofSeconds(2), json);
    }

    @Test
    void sendsSystemAndUserWithoutStreamingAndReadsAnswerAndTokens() {
        ollama.reply("/api/chat", 200, """
                {"model":"llama3.2:3b","message":{"role":"assistant","content":"Held because [1]."},
                 "done":true,"prompt_eval_count":812,"eval_count":40}""");

        Completion c = chat("").complete(new Prompt("Follow only these rules.", "Why was it held?", 300));

        assertThat(c.text()).isEqualTo("Held because [1].");
        assertThat(c.modelVersion()).isEqualTo("ollama:llama3.2:3b@a80c4f17acd5");
        assertThat(c.totalTokens()).isEqualTo(852);
        JsonNode sent = json.readTree(ollama.last("/api/chat").body());
        assertThat(sent.path("stream").asBoolean(true)).isFalse();
        assertThat(sent.path("messages").path(0).path("role").asString()).isEqualTo("system");
        assertThat(sent.path("messages").path(0).path("content").asString()).isEqualTo("Follow only these rules.");
        assertThat(sent.path("messages").path(1).path("content").asString()).isEqualTo("Why was it held?");
        assertThat(sent.path("options").path("temperature").asInt(-1)).isZero();
        assertThat(sent.path("options").path("num_predict").asInt()).isEqualTo(300);
    }

    @Test
    void refusesAModelWhoseDigestIsNotThePinnedOne() {
        ollama.reply("/api/chat", 200, "{\"message\":{\"content\":\"x\"}}");

        assertThatThrownBy(() -> chat("ffff").complete(new Prompt("s", "u", 10)))
                .isInstanceOf(ModelUnavailableException.class)
                .hasMessageContaining("ffff is pinned");
        assertThat(ollama.calls).noneMatch(c -> c.path().equals("/api/chat"));
    }

    @Test
    void acceptsThePinnedDigest() {
        ollama.reply("/api/chat", 200, "{\"message\":{\"content\":\"x\"}}");

        assertThat(chat("a80c4f17").complete(new Prompt("s", "u", 10)).text()).isEqualTo("x");
    }

    @Test
    void namesTheMissingModel() {
        var other = new OllamaAssistant(ollama.uri(), "qwen3:4b", "", Duration.ofSeconds(2), json);

        assertThatThrownBy(() -> other.complete(new Prompt("s", "u", 10)))
                .isInstanceOf(ModelUnavailableException.class)
                .hasMessageContaining("ollama pull qwen3:4b");
    }

    @Test
    void anHttpErrorOrAnUnreadableAnswerIsUnavailable() {
        ollama.reply("/api/chat", 500, "{\"error\":\"model failed to load\"}");
        assertThatThrownBy(() -> chat("").complete(new Prompt("s", "u", 10)))
                .isInstanceOf(ModelUnavailableException.class)
                .hasMessageContaining("HTTP 500");

        ollama.reply("/api/chat", 200, "not json");
        assertThatThrownBy(() -> chat("").complete(new Prompt("s", "u", 10)))
                .isInstanceOf(ModelUnavailableException.class)
                .hasMessageContaining("not JSON");

        ollama.reply("/api/chat", 200, "{\"done\":true}");
        assertThatThrownBy(() -> chat("").complete(new Prompt("s", "u", 10)))
                .isInstanceOf(ModelUnavailableException.class)
                .hasMessageContaining("message.content");
    }

    @Test
    void ollamaNotRunningIsUnavailable() {
        var down = new OllamaAssistant(
                java.net.URI.create("http://127.0.0.1:1"), "llama3.2:3b", "", Duration.ofSeconds(2), json);

        assertThatThrownBy(() -> down.complete(new Prompt("s", "u", 10)))
                .isInstanceOf(ModelUnavailableException.class)
                .hasMessageContaining("Ollama unreachable");
    }

    @Test
    void embedsAndChecksTheLength() {
        ollama.reply("/api/embed", 200, "{\"embeddings\":[[0.1,-0.2,0.3]]}");
        var embedder = new OllamaEmbedder(ollama.uri(), "nomic-embed-text", 3, Duration.ofSeconds(2), json);

        assertThat(embedder.embed("policy text")).containsExactly(0.1f, -0.2f, 0.3f);
        assertThat(embedder.modelVersion()).isEqualTo("ollama:nomic-embed-text@0a109f422b47");
        assertThat(json.readTree(ollama.last("/api/embed").body()).path("input").asString())
                .isEqualTo("policy text");

        var wrongSize = new OllamaEmbedder(ollama.uri(), "nomic-embed-text", 768, Duration.ofSeconds(2), json);
        assertThatThrownBy(() -> wrongSize.embed("x"))
                .isInstanceOf(ModelUnavailableException.class)
                .hasMessageContaining("expected 768");
    }
}
