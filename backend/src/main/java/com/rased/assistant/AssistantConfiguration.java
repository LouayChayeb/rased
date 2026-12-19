package com.rased.assistant;

import com.rased.assistant.adapter.in.CorpusLoadJob;
import com.rased.assistant.adapter.out.AssistantProperties;
import com.rased.assistant.adapter.out.CasesFactsLookup;
import com.rased.assistant.adapter.out.ClasspathCorpusSource;
import com.rased.assistant.adapter.out.FallbackAssistant;
import com.rased.assistant.adapter.out.GeminiAssistant;
import com.rased.assistant.adapter.out.GeminiEmbedder;
import com.rased.assistant.adapter.out.JdbcChunkSearch;
import com.rased.assistant.adapter.out.JdbcCorpusStore;
import com.rased.assistant.adapter.out.JdbcInteractionLog;
import com.rased.assistant.adapter.out.OllamaAssistant;
import com.rased.assistant.adapter.out.OllamaEmbedder;
import com.rased.assistant.adapter.out.RedisUsageLimiter;
import com.rased.assistant.application.AssistantService;
import com.rased.assistant.application.CorpusIngestor;
import com.rased.assistant.application.Explainer;
import com.rased.assistant.application.HybridRetriever;
import com.rased.assistant.application.InteractionRecorder;
import com.rased.assistant.port.Assistant;
import com.rased.assistant.port.CorpusStore;
import com.rased.assistant.port.Embedder;
import com.rased.assistant.port.UsageLimiter;
import com.rased.cases.api.CaseReadApi;
import java.time.Clock;
import java.util.Locale;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * Picks the model adapters from {@code rased.assistant.*} (ADR-0004). A wrong value stops the
 * start with a clear message instead of failing on the first question.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AssistantProperties.class)
class AssistantConfiguration {

    @Bean
    Assistant assistant(AssistantProperties p, JsonMapper json) {
        Assistant main = chat(p.provider(), p, json, "rased.assistant.provider");
        String fallback = p.fallback() == null ? "none" : p.fallback().strip().toLowerCase(Locale.ROOT);
        if (fallback.equals("none")
                || fallback.equals(p.provider().strip().toLowerCase(Locale.ROOT))
                || (fallback.equals("gemini") && !p.gemini().hasKey())) {
            return main;
        }
        return new FallbackAssistant(main, chat(fallback, p, json, "rased.assistant.fallback"));
    }

    @Bean
    Embedder embedder(AssistantProperties p, JsonMapper json) {
        var e = p.embedding();
        return switch (e.provider().strip().toLowerCase(Locale.ROOT)) {
            case "ollama" ->
                new OllamaEmbedder(p.ollama().url(), p.ollama().embeddingModel(), e.dimensions(), e.timeout(), json);
            case "gemini" ->
                new GeminiEmbedder(
                        p.gemini().url(),
                        p.gemini().embeddingModel(),
                        requireKey(p, "rased.assistant.embedding.provider"),
                        e.dimensions(),
                        e.timeout(),
                        json);
            default ->
                throw new IllegalStateException(
                        "rased.assistant.embedding.provider must be ollama or gemini, not " + e.provider());
        };
    }

    @Bean
    CorpusStore corpusStore(JdbcClient jdbc, JdbcTemplate template) {
        return new JdbcCorpusStore(jdbc, template, Clock.systemUTC());
    }

    @Bean
    CorpusIngestor corpusIngestor(CorpusStore store, Embedder embedder) {
        return new CorpusIngestor(new ClasspathCorpusSource("corpus"), store, embedder);
    }

    @Bean
    HybridRetriever hybridRetriever(JdbcClient jdbc, Embedder embedder) {
        return new HybridRetriever(new JdbcChunkSearch(jdbc), embedder);
    }

    @Bean
    Explainer explainer(HybridRetriever retriever, Assistant assistant) {
        return new Explainer(retriever, assistant);
    }

    @Bean
    UsageLimiter usageLimiter(StringRedisTemplate redis, AssistantProperties p) {
        return new RedisUsageLimiter(redis, p.limits().perMinute(), p.limits().tokensPerDay(), Clock.systemUTC());
    }

    @Bean
    InteractionRecorder interactionRecorder(JdbcClient jdbc, ApplicationEventPublisher events) {
        return new InteractionRecorder(new JdbcInteractionLog(jdbc), events);
    }

    @Bean
    AssistantService assistantService(
            CaseReadApi cases, Explainer explainer, UsageLimiter limiter, InteractionRecorder recorder) {
        return new AssistantService(new CasesFactsLookup(cases), explainer, limiter, recorder, Clock.systemUTC());
    }

    @Bean
    @ConditionalOnProperty(name = "rased.assistant.corpus.load", havingValue = "true", matchIfMissing = true)
    CorpusLoadJob corpusLoadJob(CorpusIngestor ingestor) {
        return new CorpusLoadJob(ingestor);
    }

    private static Assistant chat(String name, AssistantProperties p, JsonMapper json, String property) {
        return switch (name.strip().toLowerCase(Locale.ROOT)) {
            case "ollama" ->
                new OllamaAssistant(
                        p.ollama().url(), p.ollama().chatModel(), p.ollama().chatDigest(), p.timeout(), json);
            case "gemini" ->
                new GeminiAssistant(
                        p.gemini().url(), p.gemini().chatModel(), requireKey(p, property), p.timeout(), json);
            default -> throw new IllegalStateException(property + " must be ollama or gemini, not " + name);
        };
    }

    private static String requireKey(AssistantProperties p, String property) {
        if (!p.gemini().hasKey()) {
            throw new IllegalStateException(
                    property + " is gemini, but GEMINI_API_KEY is empty (create one in Google AI Studio)");
        }
        return p.gemini().apiKey();
    }
}
