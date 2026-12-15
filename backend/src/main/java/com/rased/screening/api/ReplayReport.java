package com.rased.screening.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A past decision run again with the versions it recorded (US-25, FR-AUD-03), next to the stored one.
 *
 * @param status {@code IDENTICAL}, {@code DIFFERENT}, or {@code NOT_REPLAYABLE} (see {@link #note})
 * @param decisionId the replayed decision
 * @param paymentId its payment
 * @param original the decision as stored
 * @param replayed the decision computed now; empty when the decision can't be replayed
 * @param listVersions the list versions searched, exactly those recorded (AC-US-25.2)
 * @param ruleVersion the scoring rules ({@code thresholds.yaml}) recorded
 * @param modelVersion the anomaly model recorded
 * @param monitoringVersion the behaviour rules recorded
 * @param ruleHits the behaviour rule and anomaly hits, taken from the stored decision: they depend on
 *     the customer's counters at that moment, which move on with every payment
 * @param differences one plain sentence per difference; empty when identical
 * @param note why the decision can't be replayed, or what the replay took from storage
 */
public record ReplayReport(
        Status status,
        UUID decisionId,
        UUID paymentId,
        Outcome original,
        Optional<Outcome> replayed,
        List<String> listVersions,
        String ruleVersion,
        String modelVersion,
        String monitoringVersion,
        List<RuleHitDetails> ruleHits,
        List<String> differences,
        String note) {

    public enum Status {
        IDENTICAL,
        DIFFERENT,
        NOT_REPLAYABLE
    }

    public ReplayReport {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(decisionId, "decisionId");
        Objects.requireNonNull(paymentId, "paymentId");
        Objects.requireNonNull(original, "original");
        Objects.requireNonNull(replayed, "replayed");
        listVersions = List.copyOf(listVersions);
        Objects.requireNonNull(ruleVersion, "ruleVersion");
        Objects.requireNonNull(modelVersion, "modelVersion");
        Objects.requireNonNull(monitoringVersion, "monitoringVersion");
        ruleHits = List.copyOf(ruleHits);
        differences = List.copyOf(differences);
        Objects.requireNonNull(note, "note");
    }

    /** What a decision said: outcome, reasons, risk and the name evidence behind it. */
    public record Outcome(String outcome, List<String> holdReasons, BigDecimal riskScore, List<Evidence> evidence) {
        public Outcome {
            Objects.requireNonNull(outcome, "outcome");
            holdReasons = List.copyOf(holdReasons);
            Objects.requireNonNull(riskScore, "riskScore");
            evidence = List.copyOf(evidence);
        }
    }

    /** One scored list entry, in stored order (best first). */
    public record Evidence(
            String party,
            String listVersion,
            String entryRef,
            String matchedName,
            BigDecimal finalScore,
            boolean hit) {}
}
