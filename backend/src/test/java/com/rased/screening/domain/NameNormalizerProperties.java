package com.rased.screening.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.LongRange;

/**
 * TC-10: properties of the normaliser, checked on 1,000 generated names each (jqwik). A failure
 * prints the smallest input that breaks the property.
 */
class NameNormalizerProperties {

    private final NameNormalizer normalizer = new NameNormalizer();

    @Property(tries = 1000)
    void normalisingTwice_equalsNormalisingOnce(@ForAll("names") String name) { // AC-US-08.3
        NormalizedName once = normalizer.normalize(name);

        assertThat(normalizer.normalize(once.asText())).isEqualTo(once);
    }

    @Property(tries = 1000)
    void wordOrder_neverChangesTheResult( // AC-US-08.4
            @ForAll("wordLists") List<String> words, @ForAll @LongRange(min = 0, max = 1000) long seed) {
        var shuffled = new ArrayList<>(words);
        Collections.shuffle(shuffled, new Random(seed));

        assertThat(normalizer.normalize(String.join(" ", shuffled)))
                .isEqualTo(normalizer.normalize(String.join(" ", words)));
    }

    @Property(tries = 1000)
    void wordOrder_neverChangesTheScore( // AC-US-08.4, on the score itself
            @ForAll("wordLists") List<String> words,
            @ForAll("names") String other,
            @ForAll @LongRange(min = 0, max = 1000) long seed) {
        var shuffled = new ArrayList<>(words);
        Collections.shuffle(shuffled, new Random(seed));
        var scorer = new NameMatchScorer();
        var otherName = normalizer.normalize(other);

        assertThat(scorer.score(normalizer.normalize(String.join(" ", shuffled)), otherName))
                .isEqualTo(scorer.score(normalizer.normalize(String.join(" ", words)), otherName));
    }

    @Property(tries = 1000)
    void score_isSymmetric_andBetweenZeroAndOne(@ForAll("names") String a, @ForAll("names") String b) {
        var scorer = new NameMatchScorer();
        double ab = scorer.score(normalizer.normalize(a), normalizer.normalize(b));

        assertThat(ab).isBetween(0.0, 1.0).isEqualTo(scorer.score(normalizer.normalize(b), normalizer.normalize(a)));
    }

    @Property(tries = 1000)
    void tokens_areLowercaseAsciiOrMarkers(@ForAll("names") String name) {
        for (String token : normalizer.normalize(name).tokens()) {
            assertThat(NormalizedName.isMarker(token) || token.matches("[a-z0-9]+"))
                    .as("token '%s' from '%s'", token, name)
                    .isTrue();
        }
    }

    @Property(tries = 1000)
    void anyUnicodeInput_neverFails(@ForAll String anything) {
        assertThat(normalizer.normalize(anything)).isNotNull();
    }

    @Provide
    Arbitrary<String> names() {
        return wordLists().map(words -> String.join(" ", words));
    }

    @Provide
    Arbitrary<List<String>> wordLists() {
        Arbitrary<String> latin = Arbitraries.strings()
                .withCharRange('a', 'z')
                .withCharRange('A', 'Z')
                .withChars("éèàçüöÉ'-.,")
                .ofMinLength(1)
                .ofMaxLength(12);
        Arbitrary<String> arabic =
                Arbitraries.strings().withCharRange('ء', 'ي').ofMinLength(1).ofMaxLength(8);
        Arbitrary<String> known = Arbitraries.of(
                "ben",
                "Bin",
                "IBN",
                "abd",
                "Abdel",
                "abdulrahman",
                "al",
                "El",
                "Dr.",
                "Sheikh",
                "Haj",
                "بن",
                "عبد",
                "الرحمن",
                "محمد",
                "Mohamed",
                "Ould");
        return Arbitraries.oneOf(latin, arabic, known).list().ofMinSize(1).ofMaxSize(6);
    }
}
