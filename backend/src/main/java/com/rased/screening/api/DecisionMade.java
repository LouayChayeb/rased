package com.rased.screening.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Published when a decision is stored, in the same transaction (Spring Modulith application
 * event). The audit module writes it into the hash chain (FR-AUD-01). It carries no names or
 * accounts: only ids, the outcome, the versions and which list entries scored how much.
 *
 * @param decisionId the decision
 * @param paymentId the payment
 * @param outcome {@code PASS} or {@code HOLD}
 * @param holdReasons empty for a pass
 * @param riskScore four decimals, as text
 * @param listVersions list versions searched
 * @param ruleVersion scoring rules version
 * @param modelVersion anomaly model version
 * @param monitoringVersion behaviour rules version
 * @param decidedAt when, UTC
 * @param evidence the scored list entries kept as evidence, best first
 * @param ruleHits behaviour rules that fired (US-18)
 */
public record DecisionMade(
        UUID decisionId,
        UUID paymentId,
        String outcome,
        List<String> holdReasons,
        String riskScore,
        List<String> listVersions,
        String ruleVersion,
        String modelVersion,
        String monitoringVersion,
        Instant decidedAt,
        List<EvidenceItem> evidence,
        List<RuleHitDetails> ruleHits) {

    public DecisionMade {
        holdReasons = List.copyOf(holdReasons);
        listVersions = List.copyOf(listVersions);
        evidence = List.copyOf(evidence);
        ruleHits = List.copyOf(ruleHits);
    }

    /**
     * One scored list entry.
     *
     * @param party {@code DEBTOR} or {@code CREDITOR}
     * @param listVersion e.g. {@code OFAC_SDN#3}
     * @param entryRef the entry's reference in that list
     * @param finalScore four decimals, as text
     * @param hit whether it reached the threshold
     */
    public record EvidenceItem(String party, String listVersion, String entryRef, String finalScore, boolean hit) {}
}
