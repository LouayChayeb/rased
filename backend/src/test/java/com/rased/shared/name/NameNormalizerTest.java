package com.rased.shared.name;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** TC-09: normaliser examples (AC-US-08.1, AC-US-08.2). */
class NameNormalizerTest {

    private final NameNormalizer normalizer = new NameNormalizer();

    @Test
    @DisplayName("AC-US-08.1: Arabic, French, English and 'surname, given' spellings of one name match")
    void arabicAndLatinVariants_shareSpellingKeys() {
        var arabic = normalizer.normalize("محمد بن علي");
        var french = normalizer.normalize("Mohamed Ben Ali");
        var english = normalizer.normalize("Muhammad bin Aly");
        var listStyle = normalizer.normalize("BEN ALI, Mohamed");

        assertThat(arabic.spellingKeys())
                .containsExactly("BIN", "l", "mhmd")
                .isEqualTo(french.spellingKeys())
                .isEqualTo(english.spellingKeys())
                .isEqualTo(listStyle.spellingKeys());
    }

    @Test
    void arabicName_isTransliteratedToAscii() {
        assertThat(normalizer.normalize("محمد بن علي").tokens()).containsExactly("BIN", "aly", "mhmd");
    }

    @ParameterizedTest(name = "AC-US-08.2: \"{0}\" -> {1}")
    @CsvSource(
            delimiter = '|',
            value = {
                "Dr. Ahmed Hassan | ahmed hassan",
                "Sheikh Ahmed Hassan | ahmed hassan",
                "Haj Ahmed Hassan | ahmed hassan",
                "El Hadj Ahmed Hassan | AL ahmed hassan",
                "الشيخ أحمد حسن | AL ahmd hsn",
                "Prof. Dr. Ahmed Hassan | ahmed hassan"
            })
    void titles_areRemoved(String raw, String expected) {
        assertThat(normalizer.normalize(raw).asText()).isEqualTo(sorted(expected));
    }

    @ParameterizedTest(name = "\"{0}\" -> {1}")
    @CsvSource(
            delimiter = '|',
            value = {
                "Ibn Khaldoun | BIN khaldoun",
                "Ould Abdallah | ABD BIN lah",
                "Fatma Bint Ahmed | BINT ahmed fatma",
                "فاطمة بنت أحمد | BINT ahmd fatm",
                "Abdulrahman Al-Hashimi | ABD AL hashimi rahman",
                "Abd el Kader | ABD AL kader",
                "Abdelkader | ABD kader",
                "عبد الرحمن الهاشمي | ABD AL hashmy rhmn",
                "عمر | amr"
            })
    void connectors_areMarked(String raw, String expected) {
        assertThat(normalizer.normalize(raw).asText()).isEqualTo(sorted(expected));
    }

    @Test
    void accentsPunctuationAndCase_areIgnored() {
        assertThat(normalizer.normalize("  Hélène   O'Brien-DUPONT. ").asText()).isEqualTo("dupont helene obrien");
    }

    @Test
    void otherScripts_areTransliterated() {
        assertThat(normalizer.normalize("Владимир Путин").asText()).isEqualTo("putin vladimir");
    }

    @Test
    void taMarbuta_isDropped_soOsamaMatches() {
        assertThat(normalizer.normalize("أسامة").spellingKeys())
                .isEqualTo(normalizer.normalize("Oussama").spellingKeys())
                .isEqualTo(normalizer.normalize("Usama").spellingKeys());
    }

    @Test
    void presentationForms_areUnifiedByNfkc() {
        // U+FEE3 U+FEA4 U+FEE4 U+FEAA: "محمد" written with Arabic presentation-form letters.
        assertThat(normalizer.normalize("ﻣﺤﻤﺪ")).isEqualTo(normalizer.normalize("محمد"));
    }

    @Test
    void blankOrNull_givesEmptyName() {
        assertThat(normalizer.normalize(null).isEmpty()).isTrue();
        assertThat(normalizer.normalize("  ,. ").isEmpty()).isTrue();
    }

    @Test
    void wordOrder_doesNotMatter() {
        assertThat(normalizer.normalize("Ali Mohamed Ben")).isEqualTo(normalizer.normalize("Ben Ali Mohamed"));
    }

    @ParameterizedTest(name = "FR-CAS-05: Latin form of \"{0}\" is \"{1}\"")
    @CsvSource(
            delimiter = '|',
            value = {
                "محمد بن علي | Mhmd Bn Aly",
                "Mohamed  Ben Ali | Mohamed Ben Ali",
                "Hélène Dupont | Helene Dupont",
                "عبدالرحمن | Abdalrhmn",
                "'' | ''"
            })
    void latinForm_keepsOrderAndIsReadable(String raw, String expected) {
        assertThat(normalizer.latin(raw)).isEqualTo(expected);
    }

    @Test
    void latinForm_ofBlank_isEmpty() {
        assertThat(normalizer.latin("  ")).isEmpty();
        assertThat(normalizer.latin(null)).isEmpty();
    }

    private static String sorted(String spaceSeparated) {
        return String.join(" ", new java.util.TreeSet<>(java.util.List.of(spaceSeparated.split(" "))));
    }
}
