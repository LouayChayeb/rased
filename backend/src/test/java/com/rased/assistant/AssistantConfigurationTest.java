package com.rased.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.rased.assistant.adapter.out.FallbackAssistant;
import com.rased.assistant.adapter.out.GeminiAssistant;
import com.rased.assistant.adapter.out.GeminiEmbedder;
import com.rased.assistant.adapter.out.OllamaAssistant;
import com.rased.assistant.adapter.out.OllamaEmbedder;
import com.rased.assistant.port.Assistant;
import com.rased.assistant.port.Embedder;
import com.rased.cases.api.CaseReadApi;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/** The config switch {@code rased.assistant.provider} and friends (ADR-0004). */
class AssistantConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(AssistantConfiguration.class)
            .withBean(JsonMapper.class, () -> JsonMapper.builder().build())
            .withBean(JdbcClient.class, () -> mock(JdbcClient.class))
            .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
            .withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
            .withBean(CaseReadApi.class, () -> mock(CaseReadApi.class))
            .withPropertyValues(
                    "rased.assistant.provider=ollama",
                    "rased.assistant.fallback=gemini",
                    "rased.assistant.timeout=5s",
                    "rased.assistant.embedding.provider=ollama",
                    "rased.assistant.embedding.dimensions=768",
                    "rased.assistant.embedding.timeout=5s",
                    "rased.assistant.ollama.url=http://localhost:11434",
                    "rased.assistant.ollama.chat-model=llama3.2:3b",
                    "rased.assistant.ollama.embedding-model=nomic-embed-text",
                    "rased.assistant.gemini.url=https://generativelanguage.googleapis.com",
                    "rased.assistant.gemini.chat-model=gemini-2.5-flash",
                    "rased.assistant.gemini.embedding-model=gemini-embedding-001",
                    "rased.assistant.corpus.load=false",
                    "rased.assistant.limits.per-minute=10",
                    "rased.assistant.limits.tokens-per-day=50000");

    @Test
    void ollamaAloneWhenGeminiHasNoKey() {
        runner.run(ctx -> {
            assertThat(ctx.getBean(Assistant.class)).isInstanceOf(OllamaAssistant.class);
            assertThat(ctx.getBean(Embedder.class)).isInstanceOf(OllamaEmbedder.class);
        });
    }

    @Test
    void geminiBecomesTheFallbackOnceItHasAKey() {
        runner.withPropertyValues("rased.assistant.gemini.api-key=k")
                .run(ctx -> assertThat(ctx.getBean(Assistant.class)).isInstanceOf(FallbackAssistant.class));
    }

    @Test
    void geminiCanBeTheMainModel() {
        runner.withPropertyValues(
                        "rased.assistant.provider=gemini",
                        "rased.assistant.fallback=none",
                        "rased.assistant.embedding.provider=gemini",
                        "rased.assistant.gemini.api-key=k")
                .run(ctx -> {
                    assertThat(ctx.getBean(Assistant.class)).isInstanceOf(GeminiAssistant.class);
                    assertThat(ctx.getBean(Embedder.class)).isInstanceOf(GeminiEmbedder.class);
                });
    }

    @Test
    void geminiWithoutAKeyOrAnUnknownProviderStopsTheStart() {
        runner.withPropertyValues("rased.assistant.provider=gemini")
                .run(ctx -> assertThat(ctx).getFailure().rootCause().hasMessageContaining("GEMINI_API_KEY is empty"));
        runner.withPropertyValues("rased.assistant.provider=openai")
                .run(ctx -> assertThat(ctx).getFailure().rootCause().hasMessageContaining("must be ollama or gemini"));
    }
}
