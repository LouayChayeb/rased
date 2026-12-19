package com.rased.assistant.adapter.out;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code rased.assistant.*} (ADR-0004).
 *
 * @param provider the main chat model: {@code ollama} or {@code gemini}
 * @param fallback asked only when the main one can't answer: {@code gemini}, {@code ollama} or
 *     {@code none}. A Gemini fallback without an API key counts as {@code none}.
 * @param timeout longest wait for one chat answer
 * @param embedding which model turns text into vectors
 * @param ollama the local models
 * @param gemini the cloud models (free tier)
 * @param corpus loading the reviewed documents (T-5.2)
 * @param limits per-user limits (T-5.6)
 */
@ConfigurationProperties("rased.assistant")
public record AssistantProperties(
        String provider,
        String fallback,
        Duration timeout,
        Embedding embedding,
        Ollama ollama,
        Gemini gemini,
        Corpus corpus,
        Limits limits) {

    /**
     * @param perMinute questions per user per minute (a burst up to this, then refilled)
     * @param tokensPerDay model tokens (read + written) per user per UTC day
     */
    public record Limits(int perMinute, long tokensPerDay) {}

    /** @param load {@code false} turns loading off (integration tests that don't need it) */
    public record Corpus(boolean load) {}

    /**
     * @param provider {@code ollama} or {@code gemini}. No fallback: vectors from two models can't
     *     be mixed.
     * @param dimensions length of every vector; must match the database column
     * @param timeout longest wait for one vector
     */
    public record Embedding(String provider, int dimensions, Duration timeout) {}

    /**
     * @param url where Ollama listens
     * @param chatModel e.g. {@code llama3.1:8b}
     * @param chatDigest the pinned digest (start of it is enough); blank = not pinned
     * @param embeddingModel e.g. {@code nomic-embed-text}
     */
    public record Ollama(URI url, String chatModel, String chatDigest, String embeddingModel) {}

    /**
     * @param url the Gemini API
     * @param apiKey from Google AI Studio, billing off; blank = Gemini not used
     * @param chatModel e.g. {@code gemini-2.5-flash}
     * @param embeddingModel e.g. {@code gemini-embedding-001}
     */
    public record Gemini(URI url, String apiKey, String chatModel, String embeddingModel) {

        public boolean hasKey() {
            return apiKey != null && !apiKey.isBlank();
        }

        @Override
        public String toString() {
            // never print the key, e.g. in a startup failure message
            return "Gemini[url=" + url + ", apiKey=" + (hasKey() ? "***" : "") + ", chatModel=" + chatModel
                    + ", embeddingModel=" + embeddingModel + "]";
        }
    }
}
