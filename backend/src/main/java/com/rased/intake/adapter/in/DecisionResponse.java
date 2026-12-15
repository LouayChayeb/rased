package com.rased.intake.adapter.in;

import com.rased.screening.api.ScreeningResult;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The 200 body of {@code POST /api/v1/payments} and {@code GET .../decision}. */
record DecisionResponse(
        UUID paymentId,
        UUID decisionId,
        String outcome,
        List<String> holdReasons,
        String riskScore,
        Versions versions,
        Instant decidedAt) {

    record Versions(List<String> lists, String rules, String model, String monitoring) {}

    static DecisionResponse of(ScreeningResult r) {
        return new DecisionResponse(
                r.paymentId(),
                r.decisionId(),
                r.outcome().name(),
                r.holdReasons(),
                r.riskScore().setScale(4, RoundingMode.HALF_UP).toPlainString(),
                new Versions(r.listVersions(), r.ruleVersion(), r.modelVersion(), r.monitoringVersion()),
                r.decidedAt());
    }
}
