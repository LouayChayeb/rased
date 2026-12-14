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
 */
public record CustomerHistory(List<RecordedPayment> recent, boolean firstPaymentToCountry) {

    public CustomerHistory {
        recent = List.copyOf(recent);
    }

    /** Payments received after {@code at - window} and not after {@code at}. */
    public List<RecordedPayment> within(Duration window, Instant at) {
        Instant from = at.minus(window);
        return recent.stream()
                .filter(p -> p.at().isAfter(from) && !p.at().isAfter(at))
                .toList();
    }
}
