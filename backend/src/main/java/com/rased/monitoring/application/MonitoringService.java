package com.rased.monitoring.application;

import com.rased.monitoring.api.MonitoringApi;
import com.rased.monitoring.api.MonitoringResult;
import com.rased.monitoring.api.MonitoringResult.RuleHit;
import com.rased.monitoring.api.PaymentActivity;
import com.rased.monitoring.domain.AnomalyFeatures;
import com.rased.monitoring.domain.AnomalyScore;
import com.rased.monitoring.domain.CustomerHistory;
import com.rased.monitoring.domain.RecordedPayment;
import com.rased.monitoring.domain.RuleSet;
import com.rased.monitoring.port.AnomalyScorer;
import com.rased.monitoring.port.CounterStore;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Records the payment in the customer's counters, runs the current rule set (US-18) and, when it
 * is switched on, asks the anomaly model (US-19). A model score at or above the hold level adds an
 * {@code ANOMALY} hit whose detail names the top reasons.
 */
public class MonitoringService implements MonitoringApi {

    public static final String ANOMALY = "ANOMALY";

    private final RuleSet rules;
    private final CounterStore counters;
    private final Optional<AnomalyScorer> anomaly;
    private final BigDecimal holdAt;
    private final MeterRegistry meters;

    public MonitoringService(
            RuleSet rules,
            CounterStore counters,
            Optional<AnomalyScorer> anomaly,
            BigDecimal holdAt,
            MeterRegistry meters) {
        this.rules = rules;
        this.counters = counters;
        this.anomaly = anomaly;
        this.holdAt = holdAt;
        this.meters = meters;
    }

    @Override
    public MonitoringResult evaluate(PaymentActivity activity) {
        var recorded = new RecordedPayment(activity.paymentId(), activity.amount(), activity.currency(), activity.at());
        CustomerHistory history =
                counters.recordAndRead(activity.customer(), recorded, activity.creditorCountry(), rules.lookback());
        MonitoringResult byRules = rules.evaluate(activity, history);
        var hits = new ArrayList<>(byRules.hits());
        String modelVersion = MonitoringResult.NO_MODEL;
        if (anomaly.isPresent()) {
            AnomalyScore score = anomaly.get().score(AnomalyFeatures.of(activity, history));
            modelVersion = score.modelVersion();
            meters.summary("rased.monitoring.anomaly.score")
                    .record(score.score().doubleValue());
            if (score.score().compareTo(holdAt) >= 0) {
                hits.add(new RuleHit(ANOMALY, describe(score)));
            }
        }
        hits.forEach(hit ->
                meters.counter("rased.monitoring.rule.hits", "rule", hit.rule()).increment());
        return new MonitoringResult(byRules.rulesVersion(), modelVersion, hits);
    }

    /** "score 0.998, mostly amountVsUsual (62%), isNight (21%), logAmount (17%)". */
    static String describe(AnomalyScore score) {
        String reasons = score.topReasons().stream()
                .map(r -> r.feature() + " ("
                        + r.contribution().movePointRight(2).setScale(0, RoundingMode.HALF_UP) + "%)")
                .collect(Collectors.joining(", "));
        return "anomaly score "
                + score.score().setScale(3, RoundingMode.HALF_UP).toPlainString()
                + (reasons.isEmpty() ? "" : ", mostly " + reasons);
    }

    /** Warms the anomaly model's connection up at startup, if the model is on. */
    public void warmUp() {
        anomaly.ifPresent(AnomalyScorer::warmUp);
    }
}
