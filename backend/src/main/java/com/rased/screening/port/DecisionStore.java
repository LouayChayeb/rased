package com.rased.screening.port;

import com.rased.screening.api.DecisionQuery;
import com.rased.screening.api.DecisionStats;
import com.rased.screening.api.EvidenceDetails;
import com.rased.screening.api.RuleHitDetails;
import com.rased.screening.api.ScreeningResult;
import com.rased.screening.domain.Decision;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence of decisions and their evidence. Stored decisions are never changed. */
public interface DecisionStore {

    /**
     * Stores the decision and all its evidence in one transaction. Returns false, and stores
     * nothing, when the payment already has a decision (a concurrent retry got there first).
     */
    boolean save(UUID decisionId, UUID paymentId, Decision decision, Instant decidedAt);

    Optional<ScreeningResult> findByPayment(UUID paymentId);

    Optional<ScreeningResult> findByDecision(UUID decisionId);

    /** Decisions matching the query, newest first, and how many match in all. */
    DecisionQuery.Page find(DecisionQuery query);

    /** Counts of the decisions taken from {@code from} (included) to {@code to} (excluded). */
    DecisionStats stats(Instant from, Instant to);

    /** The evidence of the payment's decision, in stored order (best first). */
    List<EvidenceDetails> evidenceForPayment(UUID paymentId);

    /** The behaviour rules that fired for the payment's decision, in stored order. */
    List<RuleHitDetails> ruleHitsForPayment(UUID paymentId);
}
