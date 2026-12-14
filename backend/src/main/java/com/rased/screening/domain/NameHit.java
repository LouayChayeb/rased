package com.rased.screening.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The evidence for one scored candidate (AC-US-09.1): which list name matched best, which tokens
 * matched, every matcher's score, the adjustments, and the final score.
 *
 * @param entryRef the list entry
 * @param matchedName the entry's name (primary or alias) that scored best, normalised
 * @param matchedTokens tokens of the screened name that found a partner in {@code matchedName}
 * @param matcherScores score of each {@link Matcher}, 0 to 1, four decimals
 * @param nameScore combined name score before adjustments
 * @param adjustments secondary checks that lowered the score; empty when none applied
 * @param finalScore name score plus adjustments, never below 0
 * @param hit true when {@code finalScore} reaches the match threshold
 */
public record NameHit(
        String entryRef,
        String matchedName,
        Set<String> matchedTokens,
        Map<Matcher, BigDecimal> matcherScores,
        BigDecimal nameScore,
        List<Adjustment> adjustments,
        BigDecimal finalScore,
        boolean hit) {

    public NameHit {
        Objects.requireNonNull(entryRef, "entryRef");
        Objects.requireNonNull(matchedName, "matchedName");
        matchedTokens = Set.copyOf(matchedTokens);
        matcherScores = Map.copyOf(matcherScores);
        Objects.requireNonNull(nameScore, "nameScore");
        adjustments = List.copyOf(adjustments);
        Objects.requireNonNull(finalScore, "finalScore");
    }
}
