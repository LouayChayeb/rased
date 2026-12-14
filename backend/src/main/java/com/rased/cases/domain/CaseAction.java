package com.rased.cases.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * What an analyst or supervisor did with a case (FR-CAS-03). Never changed once written.
 *
 * @param id the action
 * @param caseId the case
 * @param kind clear or escalate
 * @param actor who did it (username from the token)
 * @param comment why; required
 * @param risky whether it needs a second person's approval (FR-CAS-04)
 * @param at when, UTC
 */
public record CaseAction(UUID id, UUID caseId, Kind kind, String actor, String comment, boolean risky, Instant at) {

    public static final int MAX_COMMENT = 2_000;

    /** The two decisions an analyst can make about a held payment. */
    public enum Kind {
        /** Not a real match: the payment may go ahead. */
        CLEAR,
        /** Looks like a real match: report it. */
        ESCALATE
    }

    public CaseAction {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(caseId, "caseId");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(at, "at");
        if (actor == null || actor.isBlank()) {
            throw new IllegalArgumentException("an action needs an actor");
        }
        comment = requireComment(comment);
    }

    /** A comment is required, and is stored trimmed (AC-US-14.1). */
    public static String requireComment(String comment) {
        if (comment == null || comment.isBlank()) {
            throw new MissingCommentException();
        }
        String trimmed = comment.strip();
        if (trimmed.length() > MAX_COMMENT) {
            throw new IllegalArgumentException("comment longer than " + MAX_COMMENT + " characters");
        }
        return trimmed;
    }

    /** Clear and escalate, approve and reject all need a reason in words. */
    public static final class MissingCommentException extends IllegalArgumentException {
        public MissingCommentException() {
            super("a comment is required");
        }
    }
}
