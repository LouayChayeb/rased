package com.rased.cases.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A risky action waiting for, or given, a second person's decision (four-eyes, FR-CAS-04).
 *
 * @param id the approval
 * @param caseId the case
 * @param actionId the risky action it is about
 * @param proposed what the maker proposed
 * @param maker who proposed it
 * @param requestedAt when
 * @param decision the checker's decision, once made
 */
public record Approval(
        UUID id,
        UUID caseId,
        UUID actionId,
        CaseAction.Kind proposed,
        String maker,
        Instant requestedAt,
        Optional<Decision> decision) {

    /** The checker's answer. */
    public enum Result {
        APPROVE,
        REJECT
    }

    /**
     * @param checker who decided; never the maker
     * @param result approve or reject
     * @param comment why
     * @param at when
     */
    public record Decision(String checker, Result result, String comment, Instant at) {}

    public Approval {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(caseId, "caseId");
        Objects.requireNonNull(actionId, "actionId");
        Objects.requireNonNull(proposed, "proposed");
        Objects.requireNonNull(maker, "maker");
        Objects.requireNonNull(requestedAt, "requestedAt");
        Objects.requireNonNull(decision, "decision");
    }

    public static Approval requestFor(CaseAction action, UUID id) {
        return new Approval(
                id, action.caseId(), action.id(), action.kind(), action.actor(), action.at(), Optional.empty());
    }

    public boolean isPending() {
        return decision.isEmpty();
    }

    /**
     * The four-eyes rule itself: the person who proposed a risky action can never be the one who
     * approves (or rejects) it. Checked here, in the domain, so no screen or API path can skip it
     * (AC-US-15.2); the database refuses it too.
     */
    public Approval decide(String checker, Result result, String comment, Instant at) {
        if (!isPending()) {
            throw new InvalidTransitionException("approval " + id + " is already decided");
        }
        if (checker == null || checker.isBlank()) {
            throw new IllegalArgumentException("a decision needs a checker");
        }
        if (checker.equals(maker)) {
            throw new FourEyesViolationException();
        }
        return new Approval(
                id,
                caseId,
                actionId,
                proposed,
                maker,
                requestedAt,
                Optional.of(new Decision(checker, result, CaseAction.requireComment(comment), at)));
    }

    /** The maker tried to approve their own risky action. */
    public static final class FourEyesViolationException extends RuntimeException {
        public FourEyesViolationException() {
            super("the maker of a risky action cannot approve it");
        }
    }
}
