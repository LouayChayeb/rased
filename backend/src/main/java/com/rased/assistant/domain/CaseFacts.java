package com.rased.assistant.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * What the assistant may know about one case: only the fields an explanation needs (LLM02).
 * Accounts are masked; no full numbers, birth years or ids of other cases.
 *
 * <p>Two kinds of field, kept apart in the prompt. Values Rased computed itself (scores, list
 * versions, rule details) become numbered EVIDENCE sources. Text that came from outside (names,
 * references, messages, list names) only ever goes into the DATA block, which the model is told
 * never to obey (FR-AST-07).
 *
 * @param versions e.g. {@code lists OFAC_SDN#14, UN_CONSOLIDATED#118; thresholds thresholds-v2}
 */
public record CaseFacts(
        UUID caseId,
        String status,
        BigDecimal riskScore,
        List<String> holdReasons,
        String versions,
        List<NameEvidence> evidence,
        List<RuleHit> ruleHits,
        Optional<Payment> payment) {

    public CaseFacts {
        Objects.requireNonNull(caseId, "caseId");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(riskScore, "riskScore");
        holdReasons = List.copyOf(holdReasons);
        Objects.requireNonNull(versions, "versions");
        evidence = List.copyOf(evidence);
        ruleHits = List.copyOf(ruleHits);
        Objects.requireNonNull(payment, "payment");
    }

    /**
     * One scored list entry. {@code matchedName} is list text (outside data), so it goes to DATA.
     *
     * @param party {@code DEBTOR} or {@code CREDITOR}
     * @param tokensMatched tokens of the screened name that found a partner
     * @param tokensTotal tokens of the screened name
     * @param adjustments e.g. {@code BIRTH_YEAR_DIFFERS -0.15}
     */
    public record NameEvidence(
            String party,
            String listVersion,
            String entryRef,
            String matchedName,
            int tokensMatched,
            int tokensTotal,
            String matcherScores,
            BigDecimal finalScore,
            boolean hit,
            List<String> adjustments) {

        public NameEvidence {
            adjustments = List.copyOf(adjustments);
        }
    }

    /** A behaviour rule or the anomaly model; {@code detail} is written by Rased, without names. */
    public record RuleHit(String rule, String detail) {}

    /** The payment as received; every text field is outside data. */
    public record Payment(
            BigDecimal amount,
            String currency,
            String channel,
            String endToEndId,
            Optional<String> message,
            Party debtor,
            Party creditor) {}

    /** @param accountMasked e.g. {@code TN59 •••• 2345} */
    public record Party(String name, String accountMasked, String country) {}
}
