package com.rased.cases.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A read-only view of one case for other modules (the assistant, FR-AST-04). Accounts are masked
 * only; full numbers, birth years and the case's history are left out because no explanation needs
 * them (LLM02, minimal fields).
 *
 * @param status e.g. {@code ESCALATED}
 * @param listVersions e.g. {@code OFAC_SDN#14}; empty when the decision is missing
 */
public record CaseView(
        UUID caseId,
        String status,
        BigDecimal riskScore,
        List<String> holdReasons,
        List<String> listVersions,
        String ruleVersion,
        String monitoringVersion,
        String modelVersion,
        List<Evidence> evidence,
        List<RuleHit> ruleHits,
        Optional<Payment> payment) {

    public CaseView {
        Objects.requireNonNull(caseId, "caseId");
        holdReasons = List.copyOf(holdReasons);
        listVersions = List.copyOf(listVersions);
        evidence = List.copyOf(evidence);
        ruleHits = List.copyOf(ruleHits);
    }

    /**
     * One scored list entry; {@code matchedName} is the list's (normalised) name.
     *
     * @param tokensTotal tokens of the screened party's normalised name
     */
    public record Evidence(
            String party,
            String listVersion,
            String entryRef,
            String matchedName,
            int tokensMatched,
            int tokensTotal,
            Map<String, BigDecimal> matcherScores,
            BigDecimal finalScore,
            boolean hit,
            List<String> adjustments) {

        public Evidence {
            matcherScores = Map.copyOf(matcherScores);
            adjustments = List.copyOf(adjustments);
        }
    }

    public record RuleHit(String rule, String detail) {}

    public record Payment(
            BigDecimal amount,
            String currency,
            String channel,
            String endToEndId,
            Optional<String> message,
            Party debtor,
            Party creditor) {}

    /** @param accountMasked first and last four characters only */
    public record Party(String name, String accountMasked, String country) {}
}
