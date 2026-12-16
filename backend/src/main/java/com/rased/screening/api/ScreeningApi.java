package com.rased.screening.api;

import com.rased.lists.api.ListVersionPublished;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Screens payments against the current sanctions lists (FR-SCR). */
public interface ScreeningApi {

    /**
     * Screens the payment's parties, stores the decision with its evidence and versions, and
     * returns it. When screening cannot run, the result is a Hold with reason {@code
     * SCREENING_UNAVAILABLE}, never a Pass (fail closed, ADR-0003).
     */
    ScreeningResult screen(ScreeningRequest request);

    /** A stored decision by its own id. */
    Optional<ScreeningResult> decision(UUID decisionId);

    /**
     * Runs a stored decision again (US-25, FR-AUD-03): the same parties, the list versions and
     * scoring rules it recorded, and the behaviour rule hits it stored. Stores nothing.
     *
     * @throws IllegalArgumentException if there is no such decision
     */
    ReplayReport replay(
            UUID decisionId, ScreeningRequest.PartyToScreen debtor, ScreeningRequest.PartyToScreen creditor);

    /**
     * Stored decisions matching the query, newest first, with the total count (payment
     * monitoring). Reads only.
     */
    DecisionQuery.Page decisions(DecisionQuery query);

    /** Counts of the decisions taken from {@code from} (included) to {@code to} (excluded). */
    DecisionStats stats(Instant from, Instant to);

    /** The stored decision for a payment, if it was screened. */
    Optional<ScreeningResult> decisionFor(UUID paymentId);

    /** The evidence of a payment's stored decision, best first; empty if none was kept. */
    List<EvidenceDetails> evidenceFor(UUID paymentId);

    /** The behaviour rules that fired for a payment's stored decision (US-18); empty if none. */
    List<RuleHitDetails> ruleHitsFor(UUID paymentId);

    /**
     * Scores one party against only the names a list version added (US-03), with the same
     * normaliser, matchers and threshold as a payment. Returns the hits, best first; nothing is
     * stored. No search index is needed: the added names are few and come with the event.
     */
    List<ListUpdateHit> matchNewNames(ScreeningRequest.PartyToScreen party, ListVersionPublished published);
}
