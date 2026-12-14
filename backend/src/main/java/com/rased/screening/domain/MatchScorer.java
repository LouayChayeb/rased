package com.rased.screening.domain;

import com.rased.shared.name.NormalizedName;
import com.rased.shared.name.SpellingKey;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import org.apache.commons.text.similarity.JaroWinklerSimilarity;

/**
 * Scores a screened party against one list candidate (US-09, ADR-0007).
 *
 * <ol>
 *   <li>Each of the candidate's names (primary and aliases) is compared with the party's name by
 *       four {@link Matcher}s. An exact alias scores 1; otherwise the name score is the weighted
 *       average of the other three, with weights from {@link ScoringRules}.
 *   <li>The best of the candidate's names is kept.
 *   <li>Secondary checks (FR-SCR-03) lower the score when both sides give a birth year that differs
 *       by more than the tolerance, or nationalities with nothing in common. They only lower the
 *       score: a missing birth year never counts against a name, and a matching one never makes a
 *       weak name a hit.
 * </ol>
 *
 * <p>Connector markers (BIN, ABD...) are ignored: they say nothing about who the person is. Pure:
 * no clock, no I/O, so a replay gives the same score.
 */
public final class MatchScorer {

    private static final JaroWinklerSimilarity JARO_WINKLER = new JaroWinklerSimilarity();

    /** A token counts as "matched" when its Jaro-Winkler with a partner reaches this. */
    private static final double TOKEN_MATCH = 0.85;

    private static final int SCALE = 4;

    private final ScoringRules rules;

    public MatchScorer(ScoringRules rules) {
        this.rules = Objects.requireNonNull(rules, "rules");
    }

    public ScoringRules rules() {
        return rules;
    }

    /** Scores the party against every name of the candidate and keeps the best. */
    public NameHit score(Party party, Candidate candidate) {
        NormalizedName best = candidate.names().getFirst();
        Map<Matcher, Double> bestScores = matcherScores(party.name(), best);
        double bestScore = combine(bestScores);
        for (NormalizedName name :
                candidate.names().subList(1, candidate.names().size())) {
            Map<Matcher, Double> scores = matcherScores(party.name(), name);
            double s = combine(scores);
            if (s > bestScore) {
                best = name;
                bestScores = scores;
                bestScore = s;
            }
        }

        List<Adjustment> adjustments = adjustments(party, candidate);
        double finalScore = bestScore;
        for (Adjustment a : adjustments) {
            finalScore += a.delta().doubleValue();
        }
        BigDecimal rounded = round(Math.max(0.0, finalScore));

        var scores = new EnumMap<Matcher, BigDecimal>(Matcher.class);
        bestScores.forEach((m, v) -> scores.put(m, round(v)));
        return new NameHit(
                candidate.listVersion(),
                candidate.entryRef(),
                best.asText(),
                matchedTokens(party.name().nameTokens(), best.nameTokens()),
                scores,
                round(bestScore),
                adjustments,
                rounded,
                rounded.compareTo(BigDecimal.valueOf(rules.matchThreshold())) >= 0);
    }

    /**
     * Name-only score from 0 to 1, without secondary checks. Used by the accuracy job, whose
     * labelled pairs have names only.
     */
    public double nameScore(NormalizedName a, NormalizedName b) {
        return combine(matcherScores(a, b));
    }

    /** Every matcher's score for two names. Symmetric: swapping a and b gives the same scores. */
    public static Map<Matcher, Double> matcherScores(NormalizedName a, NormalizedName b) {
        SortedSet<String> tokensA = a.nameTokens();
        SortedSet<String> tokensB = b.nameTokens();
        var scores = new EnumMap<Matcher, Double>(Matcher.class);
        if (tokensA.isEmpty() || tokensB.isEmpty()) {
            for (Matcher m : Matcher.values()) {
                scores.put(m, 0.0);
            }
            return scores;
        }
        scores.put(Matcher.EXACT_ALIAS, tokensA.equals(tokensB) ? 1.0 : 0.0);
        scores.put(Matcher.TOKEN_SET, dice(tokensA, tokensB));
        scores.put(Matcher.JARO_WINKLER, (bestMatchAverage(tokensA, tokensB) + bestMatchAverage(tokensB, tokensA)) / 2);
        scores.put(Matcher.PHONETIC, dice(keys(tokensA), keys(tokensB)));
        return scores;
    }

    private double combine(Map<Matcher, Double> scores) {
        if (scores.get(Matcher.EXACT_ALIAS) == 1.0) {
            return 1.0;
        }
        double sum = 0;
        for (Matcher m : List.of(Matcher.TOKEN_SET, Matcher.JARO_WINKLER, Matcher.PHONETIC)) {
            sum += rules.weight(m) * scores.get(m);
        }
        return Math.min(1.0, sum);
    }

    private List<Adjustment> adjustments(Party party, Candidate candidate) {
        var adjustments = new ArrayList<Adjustment>(2);
        if (party.birthYear().isPresent() && candidate.birthYear().isPresent()) {
            int a = party.birthYear().get();
            int b = candidate.birthYear().get();
            if (Math.abs(a - b) > rules.birthYearTolerance()) {
                adjustments.add(new Adjustment(
                        Adjustment.Kind.BIRTH_YEAR_DIFFERS,
                        round(-rules.birthYearPenalty()),
                        "birth years differ by " + Math.abs(a - b)));
            }
        }
        if (party.nationality().isPresent()
                && !candidate.nationalities().isEmpty()
                && !candidate.nationalities().contains(party.nationality().get())) {
            adjustments.add(new Adjustment(
                    Adjustment.Kind.NATIONALITY_DIFFERS,
                    round(-rules.nationalityPenalty()),
                    party.nationality().get() + " not in " + new TreeSet<>(candidate.nationalities())));
        }
        return adjustments;
    }

    private static Set<String> matchedTokens(Set<String> screened, Set<String> listed) {
        var matched = new TreeSet<String>();
        for (String s : screened) {
            String key = SpellingKey.of(s);
            for (String l : listed) {
                if (JARO_WINKLER.apply(s, l) >= TOKEN_MATCH || (!key.isEmpty() && key.equals(SpellingKey.of(l)))) {
                    matched.add(s);
                    break;
                }
            }
        }
        return matched;
    }

    private static double dice(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0.0;
        }
        var common = new TreeSet<>(a);
        common.retainAll(b);
        return 2.0 * common.size() / (a.size() + b.size());
    }

    private static double bestMatchAverage(Set<String> from, Set<String> to) {
        double sum = 0;
        for (String f : from) {
            double best = 0;
            for (String t : to) {
                best = Math.max(best, JARO_WINKLER.apply(f, t));
            }
            sum += best;
        }
        return sum / from.size();
    }

    private static Set<String> keys(Set<String> tokens) {
        var keys = new TreeSet<String>();
        for (String t : tokens) {
            String k = SpellingKey.of(t);
            if (!k.isEmpty()) {
                keys.add(k);
            }
        }
        return keys;
    }

    private static BigDecimal round(double value) {
        return BigDecimal.valueOf(value).setScale(SCALE, RoundingMode.HALF_UP);
    }
}
