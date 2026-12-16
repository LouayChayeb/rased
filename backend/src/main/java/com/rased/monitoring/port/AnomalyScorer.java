package com.rased.monitoring.port;

import com.rased.monitoring.domain.AnomalyScore;
import java.util.Map;

/**
 * The anomaly model service (ADR-0011). Throws on any failure or timeout, so screening holds the
 * payment (fail closed, ADR-0003).
 */
public interface AnomalyScorer {

    AnomalyScore score(Map<String, Double> features);

    /** One throw-away call at startup, so the first payment doesn't meet a cold connection. Never throws. */
    default void warmUp() {}
}
