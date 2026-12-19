package com.rased.cases.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * An alert: one held payment that an analyst must review (FR-CAS-01), or a past counterparty that
 * matches a name a new list version added (FR-LST-04). Called {@code ReviewCase} because {@code
 * case} is a reserved word in Java and SQL.
 *
 * @param id the case
 * @param decisionId the Hold decision that created it; one case per decision. Empty for a
 *     list-update case
 * @param listMatch for a list-update case, the list entry the counterparty now matches; exactly
 *     one of {@code decisionId} and {@code listMatch} is present
 * @param paymentId the held payment
 * @param status where it is in its life
 * @param riskScore from the decision, 0 to 1; the queue is sorted by it (FR-CAS-02)
 * @param holdReasons why the payment was held, e.g. {@code SANCTIONS_MATCH}
 * @param openedAt when the case was created, UTC
 * @param version changes with every update; two people acting at once can't both win
 */
public record ReviewCase(
        UUID id,
        Optional<UUID> decisionId,
        Optional<ListMatch> listMatch,
        UUID paymentId,
        CaseStatus status,
        BigDecimal riskScore,
        List<String> holdReasons,
        Instant openedAt,
        int version) {

    public ReviewCase {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(decisionId, "decisionId");
        Objects.requireNonNull(listMatch, "listMatch");
        if (decisionId.isPresent() == listMatch.isPresent()) {
            throw new IllegalArgumentException("a case comes from a decision or from a list update, never both");
        }
        Objects.requireNonNull(paymentId, "paymentId");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(riskScore, "riskScore");
        Objects.requireNonNull(openedAt, "openedAt");
        holdReasons = List.copyOf(holdReasons);
        if (holdReasons.isEmpty()) {
            throw new IllegalArgumentException("a case comes from a Hold, which always has a reason");
        }
        if (riskScore.signum() < 0 || riskScore.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("risk score must be between 0 and 1");
        }
    }

    /** A new case for a held payment. */
    public static ReviewCase open(
            UUID id, UUID decisionId, UUID paymentId, BigDecimal riskScore, List<String> holdReasons, Instant at) {
        return new ReviewCase(
                id,
                Optional.of(decisionId),
                Optional.empty(),
                paymentId,
                CaseStatus.OPEN,
                riskScore,
                holdReasons,
                at,
                0);
    }

    /** Reason of every list-update case (AC-US-03.1). */
    public static final String LIST_UPDATE_MATCH = "LIST_UPDATE_MATCH";

    /**
     * A new case for a counterparty seen in a past payment that matches a newly listed name
     * (US-03). Its risk is the match score.
     */
    public static ReviewCase openForListUpdate(UUID id, ListMatch match, UUID paymentId, BigDecimal score, Instant at) {
        return new ReviewCase(
                id,
                Optional.empty(),
                Optional.of(match),
                paymentId,
                CaseStatus.OPEN,
                score,
                List.of(LIST_UPDATE_MATCH),
                at,
                0);
    }

    /**
     * The list entry a list-update case is about.
     *
     * @param listVersion the version that added the name, e.g. {@code UN_CONSOLIDATED#119}
     * @param entryRef the entry's reference in that list
     * @param party {@code DEBTOR} or {@code CREDITOR} in the payment
     */
    public record ListMatch(String listVersion, String entryRef, String party) {

        public ListMatch {
            Objects.requireNonNull(listVersion, "listVersion");
            Objects.requireNonNull(entryRef, "entryRef");
            Objects.requireNonNull(party, "party");
        }
    }

    /** The case after an action, plus the approval it needs when it is risky. */
    public record Outcome(ReviewCase updated, CaseAction action, Optional<Approval> approval) {}

    /**
     * Clear or escalate (FR-CAS-03). Risky actions don't close the case: they wait for a second
     * person (FR-CAS-04, AC-US-15.1). Risky means any escalation, and clearing a case whose risk is
     * at or above {@code highRisk}.
     */
    public Outcome act(
            CaseAction.Kind kind,
            String actor,
            String comment,
            BigDecimal highRisk,
            UUID actionId,
            UUID approvalId,
            Instant at) {
        if (!status.isOpen()) {
            throw new InvalidTransitionException("case " + id + " is " + status + "; only open cases can be acted on");
        }
        boolean risky = kind == CaseAction.Kind.ESCALATE || riskScore.compareTo(highRisk) >= 0;
        var action = new CaseAction(actionId, id, kind, actor, comment, risky, at);
        if (risky) {
            return new Outcome(
                    withStatus(CaseStatus.PENDING_APPROVAL),
                    action,
                    Optional.of(Approval.requestFor(action, approvalId)));
        }
        return new Outcome(withStatus(CaseStatus.CLEARED), action, Optional.empty());
    }

    /**
     * Applies a supervisor's decision on a pending risky action: approved, the proposal takes
     * effect; rejected, the case goes back to review.
     */
    public ReviewCase afterApproval(Approval decided) {
        if (status != CaseStatus.PENDING_APPROVAL) {
            throw new InvalidTransitionException("case " + id + " is " + status + ", not waiting for approval");
        }
        Approval.Decision d = decided.decision().orElseThrow(() -> new IllegalArgumentException("not decided"));
        if (d.result() == Approval.Result.REJECT) {
            return withStatus(CaseStatus.IN_REVIEW);
        }
        return withStatus(decided.proposed() == CaseAction.Kind.CLEAR ? CaseStatus.CLEARED : CaseStatus.ESCALATED);
    }

    /**
     * The analyst saved the report draft (FR-AST-02): only once the escalation was approved, and it
     * can be saved again while it is being edited. Rased never sends the report anywhere.
     */
    public ReviewCase reportDrafted() {
        if (status != CaseStatus.ESCALATED && status != CaseStatus.REPORT_DRAFTED) {
            throw new InvalidTransitionException(
                    "case " + id + " is " + status + "; a report draft needs an escalated case");
        }
        return withStatus(CaseStatus.REPORT_DRAFTED);
    }

    private ReviewCase withStatus(CaseStatus next) {
        return new ReviewCase(id, decisionId, listMatch, paymentId, next, riskScore, holdReasons, openedAt, version);
    }
}
