package com.rased.screening.domain;

import com.rased.shared.name.NormalizedName;
import com.rased.shared.name.SpellingKey;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import org.apache.commons.text.similarity.JaroWinklerSimilarity;

/**
 * First version of the name score (ADR-0007, week 1): how alike two normalised names are, from 0
 * (nothing in common) to 1 (same tokens). Week 2 extends it with exact-alias and phonetic matchers,
 * date of birth and nationality, and stores every matcher's score as evidence (US-09).
 *
 * <p>Two matchers, averaged with equal weights until the labelled set says otherwise:
 *
 * <ul>
 *   <li><b>Spelling keys</b>: share of {@link SpellingKey} keys the two names have in common
 *       (Dice coefficient). Catches Arabic/Latin spellings ("mhmd" vs "mohamed").
 *   <li><b>Jaro-Winkler per token</b>: each token is paired with its most similar token in the
 *       other name; the average is taken in both directions. Catches typos and tells apart names
 *       whose keys collide ("mohamed" vs "mahmoud").
 * </ul>
 *
 * <p>Connector markers (BIN, ABD...) are ignored: they say nothing about who the person is.
 * Symmetric and pure: score(a, b) == score(b, a), no I/O.
 */
public final class NameMatchScorer {

    private static final JaroWinklerSimilarity JARO_WINKLER = new JaroWinklerSimilarity();

    public double score(NormalizedName a, NormalizedName b) {
        SortedSet<String> tokensA = a.nameTokens();
        SortedSet<String> tokensB = b.nameTokens();
        if (tokensA.isEmpty() || tokensB.isEmpty()) {
            return 0.0;
        }
        return (keyScore(tokensA, tokensB) + jaroWinklerScore(tokensA, tokensB)) / 2.0;
    }

    static double keyScore(Set<String> tokensA, Set<String> tokensB) {
        Set<String> keysA = keys(tokensA);
        Set<String> keysB = keys(tokensB);
        if (keysA.isEmpty() || keysB.isEmpty()) {
            return 0.0;
        }
        var common = new TreeSet<>(keysA);
        common.retainAll(keysB);
        return 2.0 * common.size() / (keysA.size() + keysB.size());
    }

    static double jaroWinklerScore(Set<String> tokensA, Set<String> tokensB) {
        return (bestMatchAverage(tokensA, tokensB) + bestMatchAverage(tokensB, tokensA)) / 2.0;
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
}
