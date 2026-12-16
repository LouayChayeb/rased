package com.rased.screening.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Counts over the decisions taken in a time window (dashboard). Measured from stored decisions
 * only; nothing is estimated.
 *
 * @param passed decisions that let the payment go
 * @param held decisions that held it
 * @param holdReasons how often each reason was given; a held payment can have several
 * @param hourly one bucket per hour of the window, oldest first, empty hours included
 * @param riskHistogram decisions per risk score tenth: [0, 0.1), [0.1, 0.2) … [0.9, 1]
 */
public record DecisionStats(
        long passed, long held, Map<String, Long> holdReasons, List<Hour> hourly, List<Long> riskHistogram) {

    public DecisionStats {
        holdReasons = Map.copyOf(holdReasons);
        hourly = List.copyOf(hourly);
        riskHistogram = List.copyOf(riskHistogram);
    }

    /** Decisions taken in the hour starting at {@code start} (UTC). */
    public record Hour(Instant start, long passed, long held) {}
}
