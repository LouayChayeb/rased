package com.rased.screening.api;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * A known counterparty that matches a name a new list version added (US-03).
 *
 * @param listVersion the new version, e.g. {@code UN_CONSOLIDATED#119}
 * @param entryRef the list entry that matched
 * @param matchedName the entry's name that scored best, normalised
 * @param finalScore name score plus adjustments, at or above the match threshold
 */
public record ListUpdateHit(String listVersion, String entryRef, String matchedName, BigDecimal finalScore) {

    public ListUpdateHit {
        Objects.requireNonNull(listVersion, "listVersion");
        Objects.requireNonNull(entryRef, "entryRef");
        Objects.requireNonNull(matchedName, "matchedName");
        Objects.requireNonNull(finalScore, "finalScore");
    }
}
