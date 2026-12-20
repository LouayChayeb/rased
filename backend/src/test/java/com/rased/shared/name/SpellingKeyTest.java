package com.rased.shared.name;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SpellingKeyTest {

    @ParameterizedTest(name = "{0} and {1} share a key")
    @CsvSource({
        "mohamed, muhammad",
        "mohammed, mhmd",
        "ali, aly",
        "ali, ly",
        "youssef, ywsf",
        "hussein, husayn",
        "hussein, hsyn",
        "qaddafi, kadhafi",
        "khaled, khalid",
        "khaled, khald",
        "oussama, osama"
    })
    void spellingVariants_shareKey(String a, String b) {
        assertThat(SpellingKey.of(a)).isEqualTo(SpellingKey.of(b));
    }

    @ParameterizedTest(name = "{0} and {1} differ")
    @CsvSource({"ali, omar", "karim, rahim", "youssef, yassine", "khaled, walid"})
    void differentNames_differ(String a, String b) {
        assertThat(SpellingKey.of(a)).isNotEqualTo(SpellingKey.of(b));
    }

    /**
     * Known cost of dropping vowels: these different names share a key. The match scorer must use
     * other matchers (Jaro-Winkler on the full token) to tell them apart. Kept as a test so a
     * change in this behaviour is noticed.
     */
    @ParameterizedTest(name = "known collision: {0} and {1}")
    @CsvSource({"mohamed, mahmoud", "hassan, hussein", "ahmed, hamid"})
    void knownCollisions_shareKey(String a, String b) {
        assertThat(SpellingKey.of(a)).isEqualTo(SpellingKey.of(b));
    }

    @Test
    void rememberedKeys_equalFreshlyComputedOnes() {
        for (String word : new String[] {"Mohamed", "mohamed", "ouled", "chabaane", "x", ""}) {
            assertThat(SpellingKey.of(word)).isEqualTo(SpellingKey.compute(word));
            assertThat(SpellingKey.of(word)).as("second call, from memory").isEqualTo(SpellingKey.compute(word));
        }
    }
}
