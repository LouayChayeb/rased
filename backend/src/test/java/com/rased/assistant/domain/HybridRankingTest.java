package com.rased.assistant.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HybridRankingTest {

    private static Source src(String section, String content) {
        return new Source(UUID.randomUUID(), "corpus/p.md", section, "h", content, "v", 0);
    }

    @Test
    void aChunkFoundByBothSearchesBeatsOneFoundByOne() {
        Source both = src("1", "a");
        Source keywordOnly = src("2", "b");
        Source vectorOnly = src("3", "c");

        List<Source> ranked = HybridRanking.rank("q", List.of(keywordOnly, both), List.of(vectorOnly, both), 3);

        assertThat(ranked.getFirst().section()).isEqualTo("1");
    }

    @Test
    void anExactRuleNameOrSectionWinsOverMeaningAlone() {
        Source similar = src("VELOCITY", "Fast bursts of payments.");
        Source exact = src("STRUCTURING", "Payments just under the limit.");

        List<Source> ranked = HybridRanking.rank("Why STRUCTURING?", List.of(), List.of(similar, exact), 2);

        assertThat(ranked).extracting(Source::section).containsExactly("STRUCTURING", "VELOCITY");

        Source policy42 = src("4.2", "A score at or above 0.66 is a hit.");
        Source other = src("4.1", "How names are compared.");
        assertThat(HybridRanking.rank("What does 4.2 say?", List.of(other, policy42), List.of(), 1))
                .extracting(Source::section)
                .containsExactly("4.2");
    }

    @Test
    void oneSectionCannotFillTheWholeResult() {
        Source a = new Source(UUID.randomUUID(), "corpus/p.md", "1", "h", "part 1", "v", 0);
        Source b = new Source(UUID.randomUUID(), "corpus/p.md", "1", "h", "part 2", "v", 0);
        Source c = new Source(UUID.randomUUID(), "corpus/p.md", "1", "h", "part 3", "v", 0);
        Source d = src("2", "other");

        assertThat(HybridRanking.rank("q", List.of(a, b, c, d), List.of(), 4))
                .extracting(Source::content)
                .containsExactly("part 1", "part 2", "other");
    }

    @Test
    void findsCodesAndIdsInAQuestion() {
        assertThat(HybridRanking.exactTerms("Is SANCTIONS_MATCH under R.16 or policy 4.2? ok"))
                .containsExactly("SANCTIONS_MATCH", "R.16", "4.2");
    }
}
