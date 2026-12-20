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

    /** Looser than {@link #TOKEN_MATCH}: only used to count shared words ("ahmet" and "ahmad"). */
    private static final double SHARED_WORD = 0.80;

    private static final int SCALE = 4;

    private final ScoringRules rules;

    public MatchScorer(ScoringRules rules) {
        this.rules = Objects.requireNonNull(rules, "rules");
    }

    public ScoringRules rules() {
        return rules;
    }

    /**
     * Scores the party against every name of the candidate and keeps the best, after the
     * partial-name penalty: a full alias beats a one-word alias that happens to score higher.
     */
    public NameHit score(Party party, Candidate candidate) {
        NormalizedName best = null;
        Map<Matcher, Double> bestScores = null;
        double bestScore = 0;
        double bestAfterPenalty = Double.NEGATIVE_INFINITY;
        for (NormalizedName name : candidate.names()) {
            Map<Matcher, Double> scores = matcherScores(party.name(), name);
            double s = combine(scores);
            double afterPenalty = s - penalty(party.name(), name);
            if (afterPenalty > bestAfterPenalty) {
                best = name;
                bestScores = scores;
                bestScore = s;
                bestAfterPenalty = afterPenalty;
            }
        }

        List<Adjustment> adjustments = new ArrayList<>(3);
        if (commonWordPenalty(party.name(), best) > partialPenalty(party.name(), best)) {
            adjustments.add(new Adjustment(
                    Adjustment.Kind.COMMON_WORDS_ONLY,
                    round(-rules.commonWordPenalty()),
                    "only common words match: " + sharedWords(party.name().nameTokens(), best.nameTokens())));
        } else if (partialPenalty(party.name(), best) > 0) {
            adjustments.add(new Adjustment(
                    Adjustment.Kind.PARTIAL_NAME,
                    round(-rules.partialNamePenalty()),
                    matchedTokens(party.name().nameTokens(), best.nameTokens()).size() + " of "
                            + party.name().nameTokens().size() + " screened words and "
                            + matchedTokens(best.nameTokens(), party.name().nameTokens())
                                    .size() + " of "
                            + best.nameTokens().size() + " listed words match"));
        }
        adjustments.addAll(adjustments(party, candidate));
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
     * True when two names have at most one word in common (T-6.1, thresholds-v3), and at least one
     * of them has more words. Against the real lists, one shared first name ("bilal" in "Bilel
     * Haddad") or one company word ("atlas" in "Atlas Export SARL") was enough for a hit, and
     * almost every ordinary payment was held. Two names that are the same person usually share two
     * words or more, also when a father's name is left out or the order changes.
     *
     * <p>Words count as shared when they are close (Jaro-Winkler 0.80), have the same spelling key,
     * or one contains the other (glued forms: "bouzaid" and "zaid"). Company forms (co, sarl, ltd...)
     * don't count.
     */
    public static boolean isPartial(NormalizedName a, NormalizedName b) {
        SortedSet<String> tokensA = withoutCompanyForms(a.nameTokens());
        SortedSet<String> tokensB = withoutCompanyForms(b.nameTokens());
        if (tokensA.isEmpty() || tokensB.isEmpty() || tokensA.equals(tokensB)) {
            return false;
        }
        if (tokensA.size() == 1 && tokensB.size() == 1) {
            return false;
        }
        return Math.min(shared(tokensA, tokensB), shared(tokensB, tokensA)) <= 1;
    }

    private static final Set<String> COMPANY_FORMS = Set.of(
            "co",
            "company",
            "corp",
            "corporation",
            "inc",
            "llc",
            "ltd",
            "limited",
            "plc",
            "sa",
            "sarl",
            "suarl",
            "gmbh",
            "ag",
            "bv",
            "spa",
            "srl",
            "group",
            "holding",
            "the",
            "and",
            "of");

    private static SortedSet<String> withoutCompanyForms(SortedSet<String> tokens) {
        var kept = new TreeSet<>(tokens);
        kept.removeAll(COMPANY_FORMS);
        return kept.isEmpty() ? tokens : kept;
    }

    /**
     * True when the two names differ (one has a word with no partner in the other) and every word
     * they share is a common one (thresholds-v4, rare-word evidence). "Ahmed Ben Ali" and "Ahmed
     * Ali Iman" share "ahmed" and "ali", which together appear in thousands of list entries: on its
     * own that says almost nothing about who the person is. A real match also shares a distinctive
     * word, usually the family name ("Trabelsi"), or is the same name word for word.
     *
     * <p>Two names that match word for word ("Omar Hammami" and "Hammami Omar", or "Mohamed Ali"
     * and "Muhammad Aly") are never affected, even when all their words are common: that is the
     * listed name, and the birth year and nationality checks decide the rest. A shared pair is
     * common when either of its two words is in {@code common} (spellings included, see {@link CommonWords}).
     */
    public static boolean onlyCommonWordsShared(NormalizedName a, NormalizedName b, CommonWords common) {
        if (common.isEmpty()) {
            return false;
        }
        SortedSet<String> tokensA = withoutCompanyForms(a.nameTokens());
        SortedSet<String> tokensB = withoutCompanyForms(b.nameTokens());
        if (tokensA.isEmpty() || tokensB.isEmpty() || !(anyCommon(tokensA, common) || anyCommon(tokensB, common))) {
            return false;
        }
        if (shared(tokensA, tokensB) == tokensA.size() && shared(tokensB, tokensA) == tokensB.size()) {
            return false;
        }
        boolean anyShared = false;
        for (String f : tokensA) {
            for (String t : tokensB) {
                if (sameWord(f, t)) {
                    if (!common.contains(f) && !common.contains(t)) {
                        return false;
                    }
                    anyShared = true;
                }
            }
        }
        return anyShared;
    }

    private static boolean anyCommon(Set<String> tokens, CommonWords common) {
        for (String t : tokens) {
            if (common.contains(t)) {
                return true;
            }
        }
        return false;
    }

    /** How many words of {@code from} have a partner in {@code to}. */
    private static int shared(Set<String> from, Set<String> to) {
        int n = 0;
        for (String f : from) {
            for (String t : to) {
                if (sameWord(f, t)) {
                    n++;
                    break;
                }
            }
        }
        return n;
    }

    /** Words of {@code from} that have a partner in {@code to}, for the evidence text. */
    private static SortedSet<String> sharedWords(Set<String> from, Set<String> to) {
        var words = new TreeSet<String>();
        for (String f : from) {
            for (String t : to) {
                if (sameWord(f, t)) {
                    words.add(f);
                    break;
                }
            }
        }
        return words;
    }

    /**
     * Two words count as the same word when they are close (Jaro-Winkler 0.80), have the same
     * spelling key, or one contains the other (glued forms: "bouzaid" and "zaid").
     */
    private static boolean sameWord(String f, String t) {
        String key = SpellingKey.of(f);
        return JARO_WINKLER.apply(f, t) >= SHARED_WORD
                || (!key.isEmpty() && key.equals(SpellingKey.of(t)))
                || contains(f, t)
                || contains(t, f);
    }

    private static boolean contains(String longer, String shorter) {
        return shorter.length() >= 4 && longer.length() > shorter.length() && longer.contains(shorter);
    }

    /**
     * The name penalty: partial name or common words only. They don't add up: both say "the names
     * don't agree on enough", so the larger one counts.
     */
    private double penalty(NormalizedName a, NormalizedName b) {
        return Math.max(partialPenalty(a, b), commonWordPenalty(a, b));
    }

    private double partialPenalty(NormalizedName a, NormalizedName b) {
        return rules.partialNamePenalty() > 0 && isPartial(a, b) ? rules.partialNamePenalty() : 0.0;
    }

    private double commonWordPenalty(NormalizedName a, NormalizedName b) {
        return rules.commonWordPenalty() > 0 && onlyCommonWordsShared(a, b, rules.commonWords())
                ? rules.commonWordPenalty()
                : 0.0;
    }

    /**
     * Name-only score from 0 to 1: the matchers and the partial-name penalty, without the birth-year
     * and nationality checks. Used by the accuracy job, whose labelled pairs have names only.
     */
    public double nameScore(NormalizedName a, NormalizedName b) {
        return Math.max(0.0, combine(matcherScores(a, b)) - penalty(a, b));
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
