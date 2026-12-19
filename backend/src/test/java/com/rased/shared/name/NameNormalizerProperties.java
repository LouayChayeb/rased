package com.rased.shared.name;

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
public class NameNormalizerProperties {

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
    public Arbitrary<String> names() {
        return wordLists().map(words -> String.join(" ", words));
    }

    @Provide
    public Arbitrary<List<String>> wordLists() {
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

    @Property(tries = 2000)
    void plainAscii_skipsTransliteration_withTheSameResult(@ForAll("ascii") String text) { // T-6.1 fast path
        assertThat(NameNormalizer.toAscii(text)).isEqualTo(NameNormalizer.toAsciiAlways(text));
    }

    @Property(tries = 2000)
    void spellingKey_isTheSameAsTheRegexVersion(@ForAll("tokens") String token) { // T-6.1
        assertThat(SpellingKey.of(token)).isEqualTo(regexSpellingKey(token));
    }

    @Provide
    Arbitrary<String> ascii() {
        return Arbitraries.strings().withCharRange(' ', '~').ofMaxLength(40);
    }

    @Provide
    Arbitrary<String> tokens() {
        return Arbitraries.strings().withCharRange('a', 'z').ofMaxLength(14);
    }

    /** SpellingKey as it was before T-6.1 (regular expression), to check the faster one. */
    private static String regexSpellingKey(String token) {
        String s = token.toLowerCase(java.util.Locale.ROOT)
                .replace("dh", "d")
                .replace("th", "t")
                .replace("kh", "k")
                .replace("gh", "g")
                .replace("sh", "s")
                .replace("ch", "s")
                .replace("ph", "f")
                .replace("dj", "j")
                .replace("ou", "u");
        s = s.replace('q', 'k').replace('c', 'k').replace('z', 's').replace("x", "ks");
        s = s.replaceAll("[aeiouwy]", "");
        return s.replaceAll("(.)\\1+", "$1");
    }
}
