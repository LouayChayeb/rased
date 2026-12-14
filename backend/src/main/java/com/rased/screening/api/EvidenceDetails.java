package com.rased.screening.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * One scored list entry of a stored decision, for the case screen (FR-CAS-05, AC-US-09.1).
 *
 * @param party {@code DEBTOR} or {@code CREDITOR}
 * @param listVersion e.g. {@code OFAC_SDN#3}
 * @param entryRef the entry's reference in that list
 * @param matchedName the entry's name (primary or alias) that scored best, normalised
 * @param matchedTokens tokens of the screened name that found a partner, sorted
 * @param matcherScores each matcher's score, by matcher name, sorted
 * @param nameScore combined name score before adjustments
 * @param adjustments secondary checks that lowered the score
 * @param finalScore name score plus adjustments
 * @param hit whether it reached the match threshold
 */
public record EvidenceDetails(
        String party,
        String listVersion,
        String entryRef,
        String matchedName,
        List<String> matchedTokens,
        Map<String, BigDecimal> matcherScores,
        BigDecimal nameScore,
        List<AdjustmentDetails> adjustments,
        BigDecimal finalScore,
        boolean hit) {

    public EvidenceDetails {
        Objects.requireNonNull(party, "party");
        matchedTokens = List.copyOf(matchedTokens);
        matcherScores = Map.copyOf(matcherScores);
        adjustments = List.copyOf(adjustments);
    }

    /**
     * A secondary check that lowered the score.
     *
     * @param kind {@code BIRTH_YEAR_DIFFERS} or {@code NATIONALITY_DIFFERS}
     * @param delta what it did to the score (negative)
     * @param detail what was compared
     */
    public record AdjustmentDetails(String kind, BigDecimal delta, String detail) {}
}
