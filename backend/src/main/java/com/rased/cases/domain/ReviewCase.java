package com.rased.cases.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * An alert: one held payment that an analyst must review (FR-CAS-01). Called {@code ReviewCase}
 * because {@code case} is a reserved word in Java and SQL.
 *
 * @param id the case
 * @param decisionId the Hold decision that created it; one case per decision
 * @param paymentId the held payment
 * @param status where it is in its life
 * @param riskScore from the decision, 0 to 1; the queue is sorted by it (FR-CAS-02)
 * @param holdReasons why the payment was held, e.g. {@code SANCTIONS_MATCH}
 * @param openedAt when the case was created, UTC
 */
public record ReviewCase(
        UUID id,
        UUID decisionId,
        UUID paymentId,
        CaseStatus status,
        BigDecimal riskScore,
        List<String> holdReasons,
        Instant openedAt) {

    public ReviewCase {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(decisionId, "decisionId");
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
        return new ReviewCase(id, decisionId, paymentId, CaseStatus.OPEN, riskScore, holdReasons, at);
    }
}
