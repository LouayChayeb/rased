package com.rased.assistant.domain;

import java.util.Objects;

/**
 * What is sent to the chat model: fixed instructions ({@code system}) and the request with its
 * sources ({@code user}). Payment text only ever travels inside {@code user}, in a marked DATA
 * block (T-5.4).
 *
 * @param system the fixed instructions; the model is told to follow only these
 * @param user the question, the sources and the payment data
 * @param maxOutputTokens upper limit for the answer (token cap, FR-AST-06)
 */
public record Prompt(String system, String user, int maxOutputTokens) {

    public Prompt {
        Objects.requireNonNull(system, "system");
        Objects.requireNonNull(user, "user");
        if (maxOutputTokens < 1) {
            throw new IllegalArgumentException("maxOutputTokens must be at least 1");
        }
    }
}
