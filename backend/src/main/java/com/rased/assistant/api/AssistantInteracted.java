package com.rased.assistant.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Published for every assistant answer (FR-AUD-04, AC-US-20.4); the audit module records it. The
 * prompt and answer themselves stay in {@code assistant_interaction}; the audit keeps their
 * SHA-256, which proves what was sent and shown.
 *
 * @param interactionId the stored interaction, also returned to the caller
 * @param caseId the case asked about
 * @param actor username of who asked
 * @param task {@code EXPLAIN} or {@code DRAFT_REPORT}
 * @param promptSha256 hex SHA-256 of the exact prompt sent to the model
 * @param sourceRefs the corpus sections in the prompt, e.g. {@code corpus/screening-policy.md#4.2}
 * @param modelVersion which model answered
 * @param answerSha256 hex SHA-256 of the answer as shown
 * @param dontKnow whether the answer was "I don't know"
 * @param injectionFlagged whether instruction-like text was found in the payment
 * @param tokensUsed prompt and answer tokens
 * @param at when, UTC
 */
public record AssistantInteracted(
        UUID interactionId,
        UUID caseId,
        String actor,
        String task,
        String promptSha256,
        List<String> sourceRefs,
        String modelVersion,
        String answerSha256,
        boolean dontKnow,
        boolean injectionFlagged,
        int tokensUsed,
        Instant at) {

    public AssistantInteracted {
        sourceRefs = List.copyOf(sourceRefs);
    }
}
