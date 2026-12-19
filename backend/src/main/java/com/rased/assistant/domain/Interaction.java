package com.rased.assistant.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * One assistant answer as it was given (T-5.9): what was asked, the exact prompt, which corpus
 * sections it held, which model answered and what was shown.
 *
 * @param question the analyst's question, or {@code null} for "why was this held?" and reports
 * @param promptHash SHA-256 of {@code prompt.system + "\n\n" + prompt.user}
 * @param sources the corpus sections that were in the prompt
 * @param answer the text shown to the analyst (after the citation guard)
 */
public record Interaction(
        UUID id,
        UUID caseId,
        String userId,
        PromptBuilder.Task task,
        String question,
        Prompt prompt,
        String promptHash,
        List<Source> sources,
        String modelVersion,
        String answer,
        boolean dontKnow,
        boolean injectionFlagged,
        int tokensUsed,
        Instant at) {

    public Interaction {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(caseId, "caseId");
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(prompt, "prompt");
        Objects.requireNonNull(promptHash, "promptHash");
        Objects.requireNonNull(modelVersion, "modelVersion");
        Objects.requireNonNull(answer, "answer");
        Objects.requireNonNull(at, "at");
        sources = List.copyOf(sources);
    }
}
