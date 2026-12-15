package com.rased.screening.api;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Which stored decisions to list, newest first (payment monitoring).
 *
 * @param outcome only passes or only holds; empty for both
 * @param from decided at or after this time
 * @param to decided before this time
 * @param paymentIds only these payments (a search by reference or name); empty for all
 * @param page from 0
 * @param size 1 to {@link #MAX_SIZE}
 */
public record DecisionQuery(
        Optional<ScreeningResult.Outcome> outcome,
        Optional<Instant> from,
        Optional<Instant> to,
        Optional<List<UUID>> paymentIds,
        int page,
        int size) {

    public static final int MAX_SIZE = 200;

    public DecisionQuery {
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        paymentIds = paymentIds.map(List::copyOf);
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("page must be >= 0 and size between 1 and " + MAX_SIZE);
        }
    }

    /** One page of decisions and how many match in all. */
    public record Page(List<ScreeningResult> items, long total) {

        public Page {
            items = List.copyOf(items);
        }
    }
}
