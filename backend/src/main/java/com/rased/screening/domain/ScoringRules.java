package com.rased.screening.domain;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * The tunable numbers of the match score, loaded from {@code screening/thresholds.yaml}. Their
 * {@link #version()} is stored with every decision, so a past decision can be replayed with the
 * exact numbers it used.
 *
 * @param version e.g. {@code thresholds-v2}
 * @param weights weight of each matcher except {@link Matcher#EXACT_ALIAS} (an exact alias always
 *     scores 1); must add up to 1
 * @param matchThreshold a final score at or above this is a hit
 * @param birthYearTolerance years of difference ignored (typing errors, lists that round)
 * @param birthYearPenalty subtracted when birth years differ by more than the tolerance
 * @param nationalityPenalty subtracted when both nationalities are known and none is shared
 * @param partialNamePenalty subtracted when the two names only share part of their words (see
 *     {@link MatchScorer#isPartial}); 0 turns the check off
 * @param commonWordPenalty subtracted when every word the two names share is a common one (see
 *     {@link MatchScorer#onlyCommonWordsShared}); 0 turns the check off
 * @param commonWords name words found in many list entries ("mohamed", "ali"); from {@code
 *     screening/common-words.txt}
 */
public record ScoringRules(
        String version,
        Map<Matcher, Double> weights,
        double matchThreshold,
        int birthYearTolerance,
        double birthYearPenalty,
        double nationalityPenalty,
        double partialNamePenalty,
        double commonWordPenalty,
        CommonWords commonWords) {

    /** Rules without the common-word check (thresholds-v3). */
    public ScoringRules(
            String version,
            Map<Matcher, Double> weights,
            double matchThreshold,
            int birthYearTolerance,
            double birthYearPenalty,
            double nationalityPenalty,
            double partialNamePenalty) {
        this(
                version,
                weights,
                matchThreshold,
                birthYearTolerance,
                birthYearPenalty,
                nationalityPenalty,
                partialNamePenalty,
                0.0,
                CommonWords.NONE);
    }

    /** Rules without the partial-name check (thresholds-v2 and older). */
    public ScoringRules(
            String version,
            Map<Matcher, Double> weights,
            double matchThreshold,
            int birthYearTolerance,
            double birthYearPenalty,
            double nationalityPenalty) {
        this(
                version,
                weights,
                matchThreshold,
                birthYearTolerance,
                birthYearPenalty,
                nationalityPenalty,
                0.0,
                0.0,
                CommonWords.NONE);
    }

    private static final double EPSILON = 1e-9;

    public ScoringRules {
        Objects.requireNonNull(version, "version");
        weights = Map.copyOf(new EnumMap<>(weights));
        if (weights.containsKey(Matcher.EXACT_ALIAS)) {
            throw new IllegalArgumentException("EXACT_ALIAS has no weight: an exact alias always scores 1");
        }
        double sum = weights.values().stream().mapToDouble(Double::doubleValue).sum();
        if (Math.abs(sum - 1.0) > EPSILON) {
            throw new IllegalArgumentException("matcher weights must add up to 1, got " + sum);
        }
        requireBetweenZeroAndOne("matchThreshold", matchThreshold);
        requireBetweenZeroAndOne("birthYearPenalty", birthYearPenalty);
        requireBetweenZeroAndOne("nationalityPenalty", nationalityPenalty);
        requireBetweenZeroAndOne("partialNamePenalty", partialNamePenalty);
        requireBetweenZeroAndOne("commonWordPenalty", commonWordPenalty);
        Objects.requireNonNull(commonWords, "commonWords");
        if (birthYearTolerance < 0) {
            throw new IllegalArgumentException("birthYearTolerance must be >= 0");
        }
    }

    public double weight(Matcher matcher) {
        return weights.getOrDefault(matcher, 0.0);
    }

    private static void requireBetweenZeroAndOne(String name, double value) {
        if (value < 0 || value > 1) {
            throw new IllegalArgumentException(name + " must be between 0 and 1, got " + value);
        }
    }
}
