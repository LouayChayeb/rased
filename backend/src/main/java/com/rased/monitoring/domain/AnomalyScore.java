package com.rased.monitoring.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * The anomaly model's answer for one payment (FR-MON-04, AC-US-19.1).
 *
 * @param score 0 to 1: the share of training payments that look less unusual
 * @param topReasons up to 3 features, most unusual first
 * @param modelVersion e.g. {@code anomaly-iforest-1.0.0+seed42}
 */
public record AnomalyScore(BigDecimal score, List<Reason> topReasons, String modelVersion) {

    public AnomalyScore {
        Objects.requireNonNull(score, "score");
        topReasons = List.copyOf(topReasons);
        Objects.requireNonNull(modelVersion, "modelVersion");
        if (score.signum() < 0 || score.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("score must be between 0 and 1");
        }
    }

    /** One feature and its share of how unusual the payment is. */
    public record Reason(String feature, BigDecimal contribution) {
        public Reason {
            Objects.requireNonNull(feature, "feature");
            Objects.requireNonNull(contribution, "contribution");
        }
    }
}
