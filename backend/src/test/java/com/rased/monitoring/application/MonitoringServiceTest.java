package com.rased.monitoring.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.rased.monitoring.adapter.out.YamlRuleSet;
import com.rased.monitoring.api.MonitoringResult;
import com.rased.monitoring.api.PaymentActivity;
import com.rased.monitoring.domain.AnomalyScore;
import com.rased.monitoring.domain.CustomerHistory;
import com.rased.monitoring.port.AnomalyScorer;
import com.rased.monitoring.port.CounterStore;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MonitoringServiceTest {

    private static final Instant AT = Instant.parse("2026-11-10T03:14:00Z");

    private final List<Map<String, Double>> scored = new ArrayList<>();

    /** Every payment is the customer's fourth, after three of 100 TND. */
    private final CounterStore store = (customer, payment, country, lookback) ->
            new CustomerHistory(List.of(payment), false, 3, 3 * Math.log(100));

    private AnomalyScorer answering(String score) {
        return features -> {
            scored.add(features);
            return new AnomalyScore(
                    new BigDecimal(score),
                    List.of(
                            new AnomalyScore.Reason("amountVsUsual", new BigDecimal("0.6181")),
                            new AnomalyScore.Reason("isNight", new BigDecimal("0.206"))),
                    "anomaly-iforest-1.0.0+seed42");
        };
    }

    private MonitoringService service(Optional<AnomalyScorer> scorer) {
        return new MonitoringService(
                YamlRuleSet.load("rules-v1"), store, scorer, new BigDecimal("0.995"), new SimpleMeterRegistry());
    }

    private static PaymentActivity payment(String amount) {
        return new PaymentActivity(UUID.randomUUID(), "customer:C-1", new BigDecimal(amount), "TND", "TN", AT);
    }

    @Test
    void modelOff_rulesOnly_noModelVersion() {
        MonitoringResult result = service(Optional.empty()).evaluate(payment("2700"));

        assertThat(result.modelVersion()).isEqualTo("none");
        assertThat(result.hits()).isEmpty();
    }

    @Test
    void scoreAtTheHoldLevel_addsAnAnomalyHit_withItsReasons() { // AC-US-19.1
        MonitoringResult result = service(Optional.of(answering("0.995"))).evaluate(payment("2700"));

        assertThat(result.modelVersion()).isEqualTo("anomaly-iforest-1.0.0+seed42");
        assertThat(result.hits()).singleElement().satisfies(hit -> {
            assertThat(hit.rule()).isEqualTo("ANOMALY");
            assertThat(hit.detail()).isEqualTo("anomaly score 0.995, mostly amountVsUsual (62%), isNight (21%)");
        });
        assertThat(scored.getFirst().get("amountVsUsual")).isCloseTo(Math.log(27), within(1e-9));
        assertThat(scored.getFirst().get("isNight")).isEqualTo(1.0);
    }

    @Test
    void scoreBelowTheHoldLevel_onlyRecordsTheVersion() {
        MonitoringResult result = service(Optional.of(answering("0.99"))).evaluate(payment("2700"));

        assertThat(result.hits()).isEmpty();
        assertThat(result.modelVersion()).isEqualTo("anomaly-iforest-1.0.0+seed42");
    }

    @Test
    void modelFailure_isThrown_soScreeningFailsClosed() { // ADR-0003
        AnomalyScorer broken = features -> {
            throw new IllegalStateException("timeout");
        };
        assertThatThrownBy(() -> service(Optional.of(broken)).evaluate(payment("100")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void lookbackOfTheRules_isPassedToTheStore() {
        var lookbacks = new ArrayList<Duration>();
        CounterStore recording = (customer, p, country, lookback) -> {
            lookbacks.add(lookback);
            return new CustomerHistory(List.of(p), true);
        };
        new MonitoringService(
                        YamlRuleSet.load("rules-v1"),
                        recording,
                        Optional.empty(),
                        BigDecimal.ONE,
                        new SimpleMeterRegistry())
                .evaluate(payment("100"));
        assertThat(lookbacks).containsExactly(Duration.ofHours(24));
    }
}
