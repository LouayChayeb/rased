package com.rased.assistant.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Merges the keyword and vector result lists, then re-ranks (ADR-0010).
 *
 * <p><b>Merge:</b> reciprocal rank fusion. Each list gives a chunk {@code 1 / (60 + rank)}; the two
 * are added. Only ranks count, so the two very different score scales (text rank and cosine
 * distance) don't need to be made comparable, and a chunk found by both searches rises.
 *
 * <p><b>Re-rank:</b> exact terms matter in screening: a rule name ({@code STRUCTURING}), a hold
 * reason or a section ID asked about must win over a chunk that is only similar in meaning. A chunk
 * gets a bonus for each such term from the question that it contains, and its section ID being
 * named in the question counts most. At most {@link #MAX_PER_SECTION} chunks per section are kept,
 * so one long section can't fill the whole prompt.
 */
public final class HybridRanking {

    static final int RRF_K = 60;
    static final int MAX_PER_SECTION = 2;
    static final double TERM_BONUS = 0.01;
    static final double SECTION_BONUS = 0.03;

    /** Upper-case codes (STRUCTURING, SANCTIONS_MATCH) and IDs (R.16, 4.2) in a question. */
    private static final Pattern EXACT_TERM =
            Pattern.compile("\\b([A-Z][A-Z_]{3,}|[A-Z]\\.\\d+(?:\\.\\d+)*|\\d+\\.\\d+)\\b");

    private HybridRanking() {}

    public static List<Source> rank(String question, List<Source> byKeyword, List<Source> byVector, int limit) {
        Map<UUID, Source> merged = new LinkedHashMap<>();
        addRanks(merged, byKeyword);
        addRanks(merged, byVector);

        Set<String> terms = exactTerms(question);
        var reranked = new ArrayList<Source>();
        for (Source s : merged.values()) {
            double bonus = 0;
            String upper = (s.heading() + " " + s.content()).toUpperCase(Locale.ROOT);
            for (String term : terms) {
                if (term.equalsIgnoreCase(s.section())) {
                    bonus += SECTION_BONUS;
                } else if (upper.contains(term.toUpperCase(Locale.ROOT))) {
                    bonus += TERM_BONUS;
                }
            }
            reranked.add(s.withScore(s.score() + bonus));
        }
        reranked.sort(Comparator.comparingDouble(Source::score).reversed().thenComparing(Source::ref));

        var result = new ArrayList<Source>();
        Map<String, Integer> perSection = new LinkedHashMap<>();
        for (Source s : reranked) {
            if (result.size() == limit) {
                break;
            }
            if (perSection.merge(s.ref(), 1, Integer::sum) <= MAX_PER_SECTION) {
                result.add(s);
            }
        }
        return result;
    }

    static Set<String> exactTerms(String question) {
        var terms = new java.util.LinkedHashSet<String>();
        var m = EXACT_TERM.matcher(question);
        while (m.find()) {
            terms.add(m.group(1));
        }
        return terms;
    }

    private static void addRanks(Map<UUID, Source> merged, List<Source> list) {
        for (int rank = 0; rank < list.size(); rank++) {
            Source s = list.get(rank);
            double rrf = 1.0 / (RRF_K + rank + 1);
            merged.merge(s.chunkId(), s.withScore(rrf), (a, b) -> a.withScore(a.score() + rrf));
        }
    }
}
