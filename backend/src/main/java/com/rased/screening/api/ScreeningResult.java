package com.rased.screening.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * A stored decision, as other modules and the API see it (the 200 body of {@code POST
 * /api/v1/payments}).
 *
 * @param decisionId the decision
 * @param paymentId the payment it decides
 * @param outcome pass or hold
 * @param holdReasons why it is held, e.g. {@code SANCTIONS_MATCH}; empty for a pass
 * @param riskScore 0 to 1, used to rank alerts
 * @param listVersions list versions searched, e.g. {@code OFAC_SDN#3}
 * @param ruleVersion scoring rules version, e.g. {@code thresholds-v2}
 * @param modelVersion anomaly model version, {@code none} until week 4
 * @param monitoringVersion behaviour rules version, e.g. {@code rules-v1}; {@code none} when they
 *     did not run
 * @param decidedAt when, in UTC
 */
public record ScreeningResult(
        UUID decisionId,
        UUID paymentId,
        Outcome outcome,
        List<String> holdReasons,
        BigDecimal riskScore,
        List<String> listVersions,
        String ruleVersion,
        String modelVersion,
        String monitoringVersion,
        Instant decidedAt) {

    public enum Outcome {
        PASS,
        HOLD
    }

    public ScreeningResult {
        Objects.requireNonNull(decisionId, "decisionId");
        Objects.requireNonNull(paymentId, "paymentId");
        Objects.requireNonNull(outcome, "outcome");
        holdReasons = List.copyOf(holdReasons);
        Objects.requireNonNull(riskScore, "riskScore");
        listVersions = List.copyOf(listVersions);
        Objects.requireNonNull(ruleVersion, "ruleVersion");
        Objects.requireNonNull(modelVersion, "modelVersion");
        Objects.requireNonNull(monitoringVersion, "monitoringVersion");
        Objects.requireNonNull(decidedAt, "decidedAt");
    }
}
