package com.rased.screening.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.shared.ListVersionId;
import com.rased.shared.name.NameNormalizer;
import com.rased.shared.name.NameNormalizerProperties;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

/** Properties of the score, on generated names (AC-US-08.4, FR-SCR-03). */
class MatchScorerProperties {

    private static final MatchScorer SCORER = new MatchScorer(MatchScorerTest.RULES);
    private final NameNormalizer normalizer = new NameNormalizer();
    private final NameNormalizerProperties generators = new NameNormalizerProperties();

    @Property(tries = 1000)
    void wordOrder_neverChangesTheScore( // AC-US-08.4, on the score itself
            @ForAll("wordLists") List<String> words,
            @ForAll("names") String other,
            @ForAll @LongRange(min = 0, max = 1000) long seed) {
        var shuffled = new ArrayList<>(words);
        Collections.shuffle(shuffled, new Random(seed));
        var otherName = normalizer.normalize(other);

        assertThat(SCORER.nameScore(normalizer.normalize(String.join(" ", shuffled)), otherName))
                .isEqualTo(SCORER.nameScore(normalizer.normalize(String.join(" ", words)), otherName));
    }

    @Property(tries = 1000)
    void nameScore_isSymmetric_andBetweenZeroAndOne(@ForAll("names") String a, @ForAll("names") String b) {
        double ab = SCORER.nameScore(normalizer.normalize(a), normalizer.normalize(b));

        assertThat(ab)
                .isBetween(0.0, 1.0)
                .isEqualTo(SCORER.nameScore(normalizer.normalize(b), normalizer.normalize(a)));
    }

    @Property(tries = 500)
    void secondaryChecks_neverRaiseTheScore(
            @ForAll("names") String a,
            @ForAll("names") String b,
            @ForAll @IntRange(min = 1900, max = 2020) int yearA,
            @ForAll @IntRange(min = 1900, max = 2020) int yearB) {
        var candidate = new Candidate(
                new ListVersionId("OFAC_SDN", 1),
                "X",
                List.of(normalizer.normalize(b)),
                Optional.of(yearB),
                Set.of("TN"));
        var withoutChecks = SCORER.score(Party.named(normalizer.normalize(a)), candidate);
        var withChecks =
                SCORER.score(new Party(normalizer.normalize(a), Optional.of(yearA), Optional.of("FR")), candidate);

        assertThat(withChecks.finalScore()).isLessThanOrEqualTo(withoutChecks.finalScore());
    }

    @Provide
    Arbitrary<String> names() {
        return generators.names();
    }

    @Provide
    Arbitrary<List<String>> wordLists() {
        return generators.wordLists();
    }
}
