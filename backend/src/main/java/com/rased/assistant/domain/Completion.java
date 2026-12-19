package com.rased.assistant.domain;

import java.util.Objects;

/**
 * The chat model's answer.
 *
 * @param text the answer as the model wrote it (not yet checked or escaped)
 * @param modelVersion which model answered, e.g. {@code ollama:llama3.2:3b@a80c4f17acd5}; stored
 *     with every interaction (ADR-0004)
 * @param promptTokens tokens the model read
 * @param outputTokens tokens the model wrote
 */
public record Completion(String text, String modelVersion, int promptTokens, int outputTokens) {

    public Completion {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(modelVersion, "modelVersion");
    }

    /** Counted against the user's daily token cap (FR-AST-06). */
    public int totalTokens() {
        return promptTokens + outputTokens;
    }
}
