package com.rased.monitoring.domain;

import com.rased.monitoring.api.MonitoringResult;
import com.rased.monitoring.api.MonitoringResult.RuleHit;
import com.rased.monitoring.api.PaymentActivity;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * One version of the behaviour rules ({@code monitoring/rules-vN.yaml}). Evaluates every rule and
 * keeps all that fire, in a fixed order, so the same input always gives the same result (replay,
 * ADR-0009).
 *
 * @param version e.g. {@code rules-v1}
 */
public record RuleSet(
        String version, VelocityRule velocity, StructuringRule structuring, NewHighRiskCountryRule highRiskCountry) {

    public RuleSet {
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(velocity, "velocity");
        Objects.requireNonNull(structuring, "structuring");
        Objects.requireNonNull(highRiskCountry, "highRiskCountry");
    }

    /** How far back the counters must reach for every rule to see its whole window. */
    public Duration lookback() {
        return Stream.of(velocity.countWindow(), velocity.amountWindow(), structuring.window())
                .max(Duration::compareTo)
                .orElseThrow();
    }

    public MonitoringResult evaluate(PaymentActivity payment, CustomerHistory history) {
        var hits = new ArrayList<RuleHit>();
        for (Rule rule : List.<Rule>of(velocity, structuring, highRiskCountry)) {
            rule.evaluate(payment, history).ifPresent(hits::add);
        }
        return new MonitoringResult(version, hits);
    }
}
