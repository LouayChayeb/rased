package com.rased.monitoring.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * A customer's recent activity, read right after the current payment was recorded.
 *
 * @param recent payments within the longest rule window, the current one included
 * @param firstPaymentToCountry whether the current payment is the customer's first to its
 *     creditor country
 * @param priorCount how many payments the customer made before this one (all time)
 * @param priorSumLog sum of the natural logs of those payments' amounts, for the anomaly model's
 *     "usual amount"
 */
public record CustomerHistory(
        List<RecordedPayment> recent, boolean firstPaymentToCountry, long priorCount, double priorSumLog) {

    public CustomerHistory {
        recent = List.copyOf(recent);
    }

    /** History without long-term statistics (the rules don't need them). */
    public CustomerHistory(List<RecordedPayment> recent, boolean firstPaymentToCountry) {
        this(recent, firstPaymentToCountry, 0, 0.0);
    }

    /** Payments received after {@code at - window} and not after {@code at}. */
    public List<RecordedPayment> within(Duration window, Instant at) {
        Instant from = at.minus(window);
        return recent.stream()
                .filter(p -> p.at().isAfter(from) && !p.at().isAfter(at))
                .toList();
    }
}
